package com.phoneai.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Device-local, structured conversation store inspired by NanoMuse's session/message repository.
 * The existing SharedPreferences archive is imported once, then SQLite is the source of truth.
 * Message bodies stay on-device; tool payloads and secrets are deliberately not stored here.
 */
class OrionConversationRepository private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "orion_conversations.db", null, 7) {

    data class ChatEvent(
        val id: String, val sessionId: String, val messageId: String?, val type: String,
        val status: String, val summary: String, val createdAt: Long,
        val traceId: String? = null, val correlationId: String? = null,
        val evidenceJson: String? = null
    )

    data class Session(
        val id: String,
        val timestamp: Long,
        val title: String,
        val messages: List<Pair<String, String>>,
        val structuredMessages: List<OrionChatLine> = emptyList()
    )

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE sessions (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                is_active INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL(
            """CREATE TABLE messages (
                id TEXT PRIMARY KEY NOT NULL,
                session_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                content_json TEXT,
                created_at INTEGER NOT NULL,
                sort_order INTEGER NOT NULL,
                FOREIGN KEY(session_id) REFERENCES sessions(id) ON DELETE CASCADE
            )"""
        )
        db.execSQL("CREATE INDEX messages_session_order ON messages(session_id, sort_order)")
        createEventsTable(db)
        createObjectiveEvidenceTable(db)
        createSearchIndex(db, true)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createEventsTable(db)
        if (oldVersion < 3) { createObjectiveEvidenceTable(db); createSearchIndex(db, true) }

        // Migrations must be idempotent: installs may have received a partially applied
        // schema before a process was killed, and version 5 databases predate these fields.
        ensureColumn(db, "chat_events", "trace_id", "TEXT")
        ensureColumn(db, "chat_events", "correlation_id", "TEXT")
        ensureColumn(db, "chat_events", "evidence_json", "TEXT")
        if (tableExists(db, "messages")) ensureColumn(db, "messages", "content_json", "TEXT")
    }

    /**
     * Keep a newer on-disk schema when an older app build is installed temporarily.
     * SQLite columns are additive here; older code safely ignores columns it does not know.
     * Deleting/recreating this database would destroy conversation history and execution evidence.
     * A later upgrade re-runs the idempotent column checks above.
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Intentionally preserve the superset schema; never drop user data on app downgrade.
    }

    /** His own messages since a time, newest last, for the companion's memory of his days. */
    fun ownerMessagesSince(since: Long, limit: Int): List<Pair<Long, String>> =
        readableDatabase.rawQuery(
            "SELECT created_at, content FROM messages WHERE role IN ('me','user') AND created_at >= ? AND length(content) < 1500 ORDER BY created_at DESC LIMIT ?",
            arrayOf(since.toString(), limit.toString())
        ).use { c ->
            val out = ArrayList<Pair<Long, String>>()
            while (c.moveToNext()) out.add(c.getLong(0) to c.getString(1))
            out.reversed()
        }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)).use { it.moveToFirst() }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, definition: String) {
        val exists = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            var found = false
            while (cursor.moveToNext()) {
                if (cursor.getString(1).equals(column, ignoreCase = true)) {
                    found = true
                    break
                }
            }
            found
        }
        if (!exists) db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
    }

    private fun createEventsTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS chat_events (
            id TEXT PRIMARY KEY NOT NULL,
            session_id TEXT NOT NULL,
            message_id TEXT,
            event_type TEXT NOT NULL,
            status TEXT NOT NULL,
            summary TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            trace_id TEXT,
            correlation_id TEXT,
            evidence_json TEXT,
            FOREIGN KEY(session_id) REFERENCES sessions(id) ON DELETE CASCADE
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS chat_events_session_time ON chat_events(session_id, created_at)")
    }

    data class SearchHit(val sessionId: String, val turnId: String, val role: String, val timestamp: Long, val title: String, val snippet: String, val before: String, val after: String)
    data class ObjectiveEvidence(val id: String, val sessionId: String, val turnId: String?, val objectiveId: String, val tool: String, val outcome: String, val summary: String, val createdAt: Long)

    private fun createObjectiveEvidenceTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS objective_evidence (id TEXT PRIMARY KEY NOT NULL, session_id TEXT NOT NULL, turn_id TEXT, objective_id TEXT NOT NULL, tool TEXT NOT NULL, outcome TEXT NOT NULL, summary TEXT NOT NULL, created_at INTEGER NOT NULL, FOREIGN KEY(session_id) REFERENCES sessions(id) ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS objective_evidence_objective_time ON objective_evidence(objective_id, created_at)")
    }

    /** FTS4 works on a wider range of Android SQLite versions than FTS5. */
    private fun createSearchIndex(db: SQLiteDatabase, rebuild: Boolean) {
        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts4(role, content, session_id UNINDEXED, message_id UNINDEXED)")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS messages_fts_insert AFTER INSERT ON messages BEGIN INSERT INTO messages_fts(rowid,role,content,session_id,message_id) VALUES(new.rowid,new.role,new.content,new.session_id,new.id); END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS messages_fts_delete AFTER DELETE ON messages BEGIN DELETE FROM messages_fts WHERE rowid=old.rowid; END")
        db.execSQL("CREATE TRIGGER IF NOT EXISTS messages_fts_update AFTER UPDATE ON messages BEGIN DELETE FROM messages_fts WHERE rowid=old.rowid; INSERT INTO messages_fts(rowid,role,content,session_id,message_id) VALUES(new.rowid,new.role,new.content,new.session_id,new.id); END")
        if (rebuild) { db.delete("messages_fts", null, null); db.execSQL("INSERT INTO messages_fts(rowid,role,content,session_id,message_id) SELECT rowid,role,content,session_id,id FROM messages") }
    }
    private fun sanitizeEventSummary(value: String): String {
        var clean = value.replace(Regex("[\\r\\n\\t]+"), " ").take(1200)
        clean = clean.replace(Regex("(?i)(api[_ -]?key|access[_ -]?token|refresh[_ -]?token|password|passwd|secret)\\s*[:=]\\s*[^ ,;]+"), "\$1=[redacted]")
        clean = clean.replace(Regex("(?i)bearer\\s+[A-Za-z0-9._~+/-]+=*"), "Bearer [redacted]")
        clean = clean.replace(Regex("\\bsk-[A-Za-z0-9_-]{12,}\\b"), "[redacted-key]")
        return clean.take(500)
    }

    /** Store bounded, secret-free lifecycle evidence for tools and approvals in the active session. */
    @Synchronized
    fun recordEvent(context: Context, messageId: String?, type: String, status: String, summary: String, traceId: String? = null, correlationId: String? = null, evidence: OrionActivityEvidence? = null): ChatEvent? {
        migrateLegacy(context)
        val db = writableDatabase
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var sessionId = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        if (sessionId == null) {
            sessionId = prefs.getString(ACTIVE_ID, null)?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            insertSession(db, sessionId, "New chat", now, true, emptyList())
            prefs.edit().putString(ACTIVE_ID, sessionId).commit()
        }
        val event = ChatEvent(UUID.randomUUID().toString(), sessionId!!, messageId?.take(128),
            type.take(48), status.take(32), sanitizeEventSummary(summary), System.currentTimeMillis(),
            traceId?.takeIf { it.matches(Regex("^[a-fA-F0-9]{32}$")) }?.lowercase(),
            correlationId?.take(128), evidence?.let { OrionEvidenceSanitizer.evidence(it).toJson().toString().take(2000) })
        val values = ContentValues().apply {
            put("id", event.id); put("session_id", event.sessionId); put("message_id", event.messageId)
            put("event_type", event.type); put("status", event.status); put("summary", event.summary); put("created_at", event.createdAt); put("trace_id", event.traceId); put("correlation_id", event.correlationId); put("evidence_json", event.evidenceJson)
        }
        if (db.insert("chat_events", null, values) < 0) return null
        return event
    }

    /** Idempotently append a lifecycle receipt to its original session, including archived sessions. */
    @Synchronized
    fun recordEventForSession(
        context: Context,
        sessionId: String,
        eventId: String,
        type: String,
        status: String,
        summary: String
    ): ChatEvent? {
        migrateLegacy(context)
        val sid = sessionId.trim().take(128)
        val id = eventId.trim().take(128)
        if (sid.isBlank() || id.isBlank()) return null
        val db = writableDatabase
        if (!sessionExists(db, sid)) return null
        val event = ChatEvent(id, sid, null, type.take(48), status.take(32),
            sanitizeEventSummary(summary), System.currentTimeMillis())
        val values = ContentValues().apply {
            put("id", event.id); put("session_id", event.sessionId); putNull("message_id")
            put("event_type", event.type); put("status", event.status)
            put("summary", event.summary); put("created_at", event.createdAt)
        }
        val inserted = db.insertWithOnConflict("chat_events", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        if (inserted >= 0) return event
        // A retry after a crash returns the already-persisted event, never a duplicate.
        return db.rawQuery(
            "SELECT id,session_id,message_id,event_type,status,summary,created_at,trace_id,correlation_id,evidence_json FROM chat_events WHERE id=? AND session_id=?",
            arrayOf(id, sid)
        ).use { c ->
            if (c.moveToFirst()) ChatEvent(c.getString(0), c.getString(1), c.getString(2),
                c.getString(3), c.getString(4), c.getString(5), c.getLong(6), c.getString(7), c.getString(8), c.getString(9)) else null
        }
    }

    /**
     * Atomically claim a one-shot lifecycle transition. Unlike recordEventForSession, this
     * returns false when another caller/process already claimed the same event ID.
     */
    @Synchronized
    fun claimEventForSession(
        context: Context, sessionId: String, eventId: String,
        type: String, status: String, summary: String
    ): Boolean {
        val sid = sessionId.trim().take(128)
        val id = eventId.trim().take(128)
        if (sid.isBlank() || id.isBlank()) return false
        migrateLegacy(context)
        val db = writableDatabase
        if (!sessionExists(db, sid)) return false
        val values = ContentValues().apply {
            put("id", id); put("session_id", sid); putNull("message_id")
            put("event_type", type.take(48)); put("status", status.take(32))
            put("summary", sanitizeEventSummary(summary)); put("created_at", System.currentTimeMillis())
        }
        return db.insertWithOnConflict("chat_events", null, values, SQLiteDatabase.CONFLICT_IGNORE) >= 0
    }

    /** Check an idempotent lifecycle receipt in its original session after process restart. */
    @Synchronized
    fun hasEventForSession(context: Context, sessionId: String, eventId: String): Boolean {
        val sid = sessionId.trim().take(128)
        val id = eventId.trim().take(128)
        if (sid.isBlank() || id.isBlank()) return false
        migrateLegacy(context)
        return readableDatabase.rawQuery(
            "SELECT 1 FROM chat_events WHERE id=? AND session_id=? LIMIT 1",
            arrayOf(id, sid)
        ).use { it.moveToFirst() }
    }

    /** Verify provenance against an actual stored transcript turn before recording a decision. */
    @Synchronized
    fun findTranscriptEvidence(context: Context, sourceRole: String, excerpt: String, turnId: String? = null): Pair<String, String>? {
        migrateLegacy(context)
        val role = when (sourceRole.trim().lowercase()) {
            "user" -> "me"
            "assistant" -> "ai"
            else -> return null
        }
        val needle = excerpt.trim().take(1200)
        if (needle.length < 12) return null
        val sql = if (turnId.isNullOrBlank())
            "SELECT session_id,id FROM messages WHERE role=? AND instr(content,?)>0 ORDER BY created_at DESC LIMIT 1"
        else
            "SELECT session_id,id FROM messages WHERE role=? AND id=? AND instr(content,?)>0 LIMIT 1"
        val args = if (turnId.isNullOrBlank()) arrayOf(role, needle) else arrayOf(role, turnId, needle)
        return readableDatabase.rawQuery(sql, args).use { c ->
            if (c.moveToFirst()) c.getString(0) to c.getString(1) else null
        }
    }

    /** Search active and archived sessions locally; every result includes stable session/turn references. */
    @Synchronized
    fun searchHistory(context: Context, query: String, limit: Int = 8): List<SearchHit> {
        migrateLegacy(context)
        val stopWords = setOf("the", "and", "for", "with", "from", "that", "this", "it", "its", "please", "continue", "finish", "complete", "remaining", "outstanding", "previous", "task", "work", "fix", "test", "verify", "everything", "last", "time", "earlier", "chat", "discussed", "talked", "about", "what", "as", "our", "where", "we", "your", "you", "actual", "history", "conversation", "conversations", "orion", "search", "tell", "incomplete", "agreed", "next")
        val terms = Regex("[\\p{L}\\p{N}_-]{2,}").findAll(query.lowercase()).map { it.value.take(48) }.filterNot { it in stopWords }.distinct().take(8).toList()
        if (terms.isEmpty()) return emptyList()
        val match = terms.joinToString(" OR ") { "\"" + it.replace("\"", "\"\"") + "\"" }
        val db = readableDatabase
        val result = ArrayList<SearchHit>()
        // FTS OR keeps recall broad; rank by the number of concrete query terms in the
        // matched turn/title before applying recency and user-turn tie-breakers.
        val contentScore = terms.joinToString(" + ") { "CASE WHEN instr(lower(m.content), ?) > 0 THEN 2 ELSE 0 END" }
        val titleScore = terms.joinToString(" + ") { "CASE WHEN instr(lower(s.title), ?) > 0 THEN 1 ELSE 0 END" }
        val sql = "SELECT f.session_id,f.message_id,f.role,m.created_at,s.title,m.content,m.sort_order FROM messages_fts f JOIN messages m ON m.id=f.message_id JOIN sessions s ON s.id=f.session_id WHERE messages_fts MATCH ? ORDER BY ($contentScore + $titleScore) DESC, CASE WHEN f.role='me' OR f.role='user' THEN 0 ELSE 1 END, m.created_at DESC LIMIT ?"
        val queryArgs = ArrayList<String>().apply {
            add(match)
            terms.forEach { add(it) }
            terms.forEach { add(it) }
            add(limit.coerceIn(1, 12).toString())
        }
        db.rawQuery(sql, queryArgs.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                val sid = c.getString(0); val turn = c.getString(1); val order = c.getInt(6)
                var before = ""; var after = ""
                db.rawQuery("SELECT sort_order,role,content FROM messages WHERE session_id=? AND sort_order BETWEEN ? AND ? ORDER BY sort_order", arrayOf(sid,(order-1).toString(),(order+1).toString())).use { around ->
                    while (around.moveToNext()) {
                        val line = around.getString(1) + ": " + around.getString(2).take(420)
                        if (around.getInt(0) < order) before = line
                        if (around.getInt(0) > order) after = line
                    }
                }
                val content = c.getString(5)
                val lower = content.lowercase()
                val matchAt = terms.map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
                val start = (matchAt - 100).coerceAtLeast(0)
                val end = (start + 360).coerceAtMost(content.length)
                val snippet = (if (start > 0) "…" else "") + content.substring(start, end) + if (end < content.length) "…" else ""
                result += SearchHit(sid,turn,c.getString(2),c.getLong(3),c.getString(4),snippet,before,after)
            }
        }
        return result
    }

    /** Most recent conversation turns, used only when a vague reference has no searchable terms. */
    @Synchronized
    fun recentHistory(context: Context, limit: Int = 8): List<SearchHit> {
        migrateLegacy(context)
        val db = readableDatabase
        val rows = ArrayList<SearchHit>()
        val sql = "SELECT m.session_id,m.id,m.role,m.created_at,s.title,m.content FROM messages m JOIN sessions s ON s.id=m.session_id WHERE m.session_id=(SELECT id FROM sessions ORDER BY updated_at DESC LIMIT 1) ORDER BY m.sort_order DESC LIMIT ?"
        db.rawQuery(sql, arrayOf(limit.coerceIn(1, 12).toString())).use { c ->
            while (c.moveToNext()) rows += SearchHit(c.getString(0),c.getString(1),c.getString(2),c.getLong(3),c.getString(4),c.getString(5).take(600),"","")
        }
        return rows
    }

    /** The last few lines of the most recent chat that is NOT the open one: what a new chat should know about how the previous one ended. Oldest first. */
    @Synchronized
    fun previousChatTail(context: Context, limit: Int = 4): Pair<SearchHit?, List<SearchHit>> {
        migrateLegacy(context)
        val db = readableDatabase
        val rows = ArrayList<SearchHit>()
        val sid = db.rawQuery("SELECT id FROM sessions WHERE is_active=0 ORDER BY updated_at DESC LIMIT 1", null).use { c -> if (c.moveToFirst()) c.getString(0) else null }
            ?: return Pair(null, rows)
        val sql = "SELECT m.session_id,m.id,m.role,m.created_at,s.title,m.content FROM messages m JOIN sessions s ON s.id=m.session_id WHERE m.session_id=? ORDER BY m.sort_order DESC LIMIT ?"
        db.rawQuery(sql, arrayOf(sid, limit.coerceIn(1, 8).toString())).use { c ->
            while (c.moveToNext()) rows += SearchHit(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4), c.getString(5).take(500), "", "")
        }
        rows.reverse()
        return Pair(rows.firstOrNull(), rows)
    }

    /** Record the actual executor result against the active session and objective ID. */
    @Synchronized
    fun recordObjectiveEvidence(context: Context, objectiveId: String, tool: String, outcome: String, summary: String, turnId: String? = null): ObjectiveEvidence? {
        if (objectiveId.isBlank() || tool.isBlank()) return null
        migrateLegacy(context)
        val db = writableDatabase
        val sid = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use { if (it.moveToFirst()) it.getString(0) else null } ?: return null
        val sourceTurnId = turnId?.take(128) ?: db.rawQuery("SELECT id FROM messages WHERE session_id=? AND role!=? ORDER BY sort_order DESC LIMIT 1", arrayOf(sid, "ai")).use { if (it.moveToFirst()) it.getString(0) else null }
        val evidence = ObjectiveEvidence(UUID.randomUUID().toString(),sid,sourceTurnId,objectiveId.take(40),tool.take(80),outcome.take(24),sanitizeEventSummary(summary),System.currentTimeMillis())
        val values = ContentValues().apply { put("id",evidence.id); put("session_id",sid); put("turn_id",evidence.turnId); put("objective_id",evidence.objectiveId); put("tool",evidence.tool); put("outcome",evidence.outcome); put("summary",evidence.summary); put("created_at",evidence.createdAt) }
        return if (db.insert("objective_evidence",null,values) >= 0) evidence else null
    }

    @Synchronized
    fun objectiveEvidence(context: Context, objectiveId: String): List<ObjectiveEvidence> {
        migrateLegacy(context)
        val out = ArrayList<ObjectiveEvidence>()
        readableDatabase.rawQuery("SELECT id,session_id,turn_id,objective_id,tool,outcome,summary,created_at FROM objective_evidence WHERE objective_id=? ORDER BY created_at",arrayOf(objectiveId)).use { c ->
            while (c.moveToNext()) out += ObjectiveEvidence(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6),c.getLong(7))
        }
        return out
    }

    /** Retrieve the complete bounded lifecycle for one W3C trace ID, newest first. */
    @Synchronized
    fun eventsForTrace(context: Context, traceId: String): List<ChatEvent> {
        val id = traceId.trim().lowercase()
        if (!id.matches(Regex("^[a-f0-9]{32}$"))) return emptyList()
        migrateLegacy(context)
        val result = mutableListOf<ChatEvent>()
        readableDatabase.rawQuery(
            "SELECT id,session_id,message_id,event_type,status,summary,created_at,trace_id,correlation_id,evidence_json FROM chat_events WHERE trace_id=? ORDER BY created_at ASC",
            arrayOf(id)
        ).use { c ->
            while (c.moveToNext()) result.add(
                ChatEvent(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getString(5), c.getLong(6), c.getString(7), c.getString(8), c.getString(9))
            )
        }
        return result
    }

    fun eventsForActive(context: Context): List<ChatEvent> {
        migrateLegacy(context)
        val db = readableDatabase
        val id = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
            if (it.moveToFirst()) it.getString(0) else return emptyList()
        }
        val result = ArrayList<ChatEvent>()
        db.rawQuery("SELECT id,session_id,message_id,event_type,status,summary,created_at,trace_id,correlation_id,evidence_json FROM chat_events WHERE session_id=? ORDER BY created_at ASC", arrayOf(id)).use { c ->
            while (c.moveToNext()) result.add(ChatEvent(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getLong(6), c.getString(7), c.getString(8), c.getString(9)))
        }
        return result
    }

    /** Restore durable activity receipts for an active or archived conversation by stable ID. */
    @Synchronized
    fun eventsForSession(context: Context, sessionId: String): List<ChatEvent> {
        val id = sessionId.trim().take(128)
        if (id.isBlank()) return emptyList()
        migrateLegacy(context)
        val result = ArrayList<ChatEvent>()
        readableDatabase.rawQuery(
            "SELECT id,session_id,message_id,event_type,status,summary,created_at,trace_id,correlation_id,evidence_json FROM chat_events WHERE session_id=? ORDER BY created_at ASC",
            arrayOf(id)
        ).use { c ->
            while (c.moveToNext()) result.add(
                ChatEvent(c.getString(0), c.getString(1), c.getString(2), c.getString(3),
                    c.getString(4), c.getString(5), c.getLong(6), c.getString(7), c.getString(8), c.getString(9))
            )
        }
        return result
    }

    private fun clean(turns: List<Pair<String, String>>) =
        turns.filter { (kind, text) -> persistable(kind, text) }
            .takeLast(MAX_TURNS).map { it.first to it.second.take(MAX_TEXT) }

    @Synchronized
    fun migrateLegacy(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(MIGRATED, false)) return
        val db = writableDatabase
        db.beginTransaction()
        var transactionCommitted = false
        try {
            val active = readLegacyMessages(prefs.getString(ACTIVE_KEY, null))
            if (active.isNotEmpty()) {
                val id = prefs.getString(ACTIVE_ID, null)?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                insertSession(db, id, titleFor(active), System.currentTimeMillis(), true, active)
                prefs.edit().putString(ACTIVE_ID, id).commit()
            }
            val archives = try { JSONArray(prefs.getString(ARCHIVE_KEY, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
            for (i in 0 until archives.length()) {
                val item = archives.optJSONObject(i) ?: continue
                val turns = readLegacyMessages(item.optJSONArray("messages")?.toString())
                if (turns.isEmpty()) continue
                val timestamp = item.optLong("timestamp", System.currentTimeMillis() + i)
                val title = item.optString("title", titleFor(turns)).take(64).ifBlank { titleFor(turns) }
                val id = item.optString("sessionId").takeIf { it.isNotBlank() }
                    ?: "legacy-$timestamp-${title.hashCode().toUInt().toString(16)}"
                if (!sessionExists(db, id)) insertSession(db, id, title, timestamp, false, turns)
            }
            db.setTransactionSuccessful()
            transactionCommitted = true
        } finally {
            db.endTransaction()
        }
        if (transactionCommitted) prefs.edit().putBoolean(MIGRATED, true).commit()
    }

    @Synchronized
    fun activeSessionId(context: Context): String? {
        migrateLegacy(context)
        return readableDatabase.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    @Synchronized
    fun loadActive(context: Context): List<Pair<String, String>> {
        migrateLegacy(context)
        val db = readableDatabase
        val id = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: return emptyList()
        return readMessages(db, id)
    }

    @Synchronized
    fun loadActiveStructured(context: Context): List<OrionChatLine> {
        migrateLegacy(context)
        val db = readableDatabase
        val id = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: return emptyList()
        return readStructuredMessages(db, id)
    }

    @Synchronized
    fun saveActive(context: Context, transcript: List<Pair<String, String>>) {
        migrateLegacy(context)
        val turns = clean(transcript)
        val db = writableDatabase
        db.beginTransaction()
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            var id = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            val sessionId = id ?: UUID.randomUUID().toString().also { freshId ->
                prefs.edit().putString(ACTIVE_ID, freshId).commit()
                insertSession(db, freshId, titleFor(turns), System.currentTimeMillis(), true, emptyList())
            }
            val now = System.currentTimeMillis()
            val title = titleFor(turns)
            db.update("sessions", ContentValues().apply {
                put("title", title)
                put("updated_at", now)
            }, "id=?", arrayOf(sessionId))
            val preservedIds = HashMap<Int, String>()
            db.rawQuery("SELECT id,role,content,sort_order FROM messages WHERE session_id=?", arrayOf(sessionId)).use { rows ->
                while (rows.moveToNext()) {
                    val order = rows.getInt(3)
                    if (order in turns.indices && rows.getString(1) == turns[order].first && rows.getString(2) == turns[order].second) preservedIds[order] = rows.getString(0)
                }
            }
            db.delete("messages", "session_id=?", arrayOf(sessionId))
            turns.forEachIndexed { index, pair ->
                insertMessage(db, sessionId, pair.first, pair.second, now + index, index, preservedIds[index] ?: UUID.randomUUID().toString())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun saveActiveStructured(context: Context, linesIn: List<OrionChatLine>) {
        // A save that carries only what was said extends the stored chat; it never drops the cards and pictures the screen saved.
        val lines = if (linesIn.all { it.kind == "me" || it.kind == "ai" }) OrionChatMerge.mergeSlim(loadActiveStructured(context), linesIn) else linesIn
        val persisted = lines.map { it.copy(text = encodeLine(it)) }.filter { persistable(it.kind, it.text) }
            .takeLast(MAX_TURNS).map { it.copy(text = it.text.take(MAX_TEXT)) }
        val previous = loadActiveStructured(context)
        val merged = persisted.mapIndexed { index, line ->
            val old = previous.getOrNull(index)
            if (old != null && old.kind == line.kind && encodeLine(old) == line.text &&
                line.content.blocks.all { it is OrionMessageBlock.Text } &&
                old.content.blocks.any { it !is OrionMessageBlock.Text }) line.copy(content = old.content)
            else line
        }
        saveActive(context, merged.map { it.kind to it.text })
        activeSessionId(context)?.let { persistStructuredMessages(it, merged) }
    }

    @Synchronized
    fun archiveAndClear(context: Context, transcript: List<Pair<String, String>>) {
        migrateLegacy(context)
        val turns = clean(transcript)
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = db.rawQuery("SELECT id FROM sessions WHERE is_active=1 ORDER BY updated_at DESC LIMIT 1", null).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
            if (turns.any { it.first == "me" }) {
                val sessionId = id ?: UUID.randomUUID().toString()
                if (id == null) insertSession(db, sessionId, titleFor(turns), System.currentTimeMillis(), false, emptyList())
                db.update("sessions", ContentValues().apply {
                    put("title", titleFor(turns))
                    put("updated_at", System.currentTimeMillis())
                    put("is_active", 0)
                }, "id=?", arrayOf(sessionId))
                val preservedIds = HashMap<Int, String>()
                db.rawQuery("SELECT id,role,content,sort_order FROM messages WHERE session_id=?", arrayOf(sessionId)).use { rows ->
                    while (rows.moveToNext()) {
                        val order = rows.getInt(3)
                        if (order in turns.indices && rows.getString(1) == turns[order].first && rows.getString(2) == turns[order].second) preservedIds[order] = rows.getString(0)
                    }
                }
                db.delete("messages", "session_id=?", arrayOf(sessionId))
                val now = System.currentTimeMillis()
                turns.forEachIndexed { index, pair -> insertMessage(db, sessionId, pair.first, pair.second, now + index, index, preservedIds[index] ?: UUID.randomUUID().toString()) }
            } else if (id != null) {
                db.delete("sessions", "id=?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ACTIVE_KEY).remove(ACTIVE_ID).commit()
    }

    @Synchronized
    fun archiveAndClearStructured(context: Context, lines: List<OrionChatLine>) {
        val sessionId = activeSessionId(context)
        val persisted = lines.map { it.copy(text = encodeLine(it)) }.filter { persistable(it.kind, it.text) }
            .takeLast(MAX_TURNS).map { it.copy(text = it.text.take(MAX_TEXT)) }
        val previous = loadActiveStructured(context)
        val merged = persisted.mapIndexed { index, line ->
            val old = previous.getOrNull(index)
            if (old != null && old.kind == line.kind && encodeLine(old) == line.text &&
                line.content.blocks.all { it is OrionMessageBlock.Text } &&
                old.content.blocks.any { it !is OrionMessageBlock.Text }) line.copy(content = old.content)
            else line
        }
        archiveAndClear(context, merged.map { it.kind to it.text })
        if (sessionId != null) persistStructuredMessages(sessionId, merged)
    }

    @Synchronized
    fun structuredMessagesForSession(context: Context, sessionId: String): List<OrionChatLine> {
        if (sessionId.isBlank()) return emptyList()
        migrateLegacy(context)
        return readStructuredMessages(readableDatabase, sessionId)
    }

    @Synchronized
    fun archived(context: Context): List<Session> {
        migrateLegacy(context)
        val db = readableDatabase
        val result = ArrayList<Session>()
        db.rawQuery("SELECT id,title,updated_at FROM sessions WHERE is_active=0 ORDER BY updated_at DESC LIMIT $MAX_CHATS", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                result.add(Session(id, c.getLong(2), c.getString(1), readMessages(db, id), readStructuredMessages(db, id)))
            }
        }
        return result
    }

    @Synchronized
    fun renameArchivedById(context: Context, sessionId: String, title: String): Boolean {
        migrateLegacy(context)
        val safeTitle = title.replace(Regex("\\s+"), " ").trim().take(80)
        if (safeTitle.isBlank()) return false
        val values = ContentValues().apply { put("title", safeTitle); put("updated_at", System.currentTimeMillis()) }
        return writableDatabase.update("sessions", values, "id=? AND is_active=0", arrayOf(sessionId)) == 1
    }

    @Synchronized
    fun deleteArchivedById(context: Context, sessionId: String): Boolean {
        migrateLegacy(context)
        return writableDatabase.delete("sessions", "id=? AND is_active=0", arrayOf(sessionId)) > 0
    }

    /** Switch the active pointer to the exact archived session ID; keep all other sessions intact. */
    @Synchronized
    fun restoreArchivedById(context: Context, sessionId: String): List<Pair<String, String>>? {
        migrateLegacy(context)
        val db = writableDatabase
        db.beginTransaction()
        try {
            val exists = db.rawQuery("SELECT is_active FROM sessions WHERE id=?", arrayOf(sessionId)).use {
                it.moveToFirst() && it.getInt(0) == 0
            }
            if (!exists) return null
            db.update("sessions", ContentValues().apply { put("is_active", 0) }, "is_active=1", null)
            val changed = db.update("sessions", ContentValues().apply { put("is_active", 1); put("updated_at", System.currentTimeMillis()) },
                "id=? AND is_active=0", arrayOf(sessionId))
            if (changed != 1) return null
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit().putString(ACTIVE_ID, sessionId).commit()
            val messages = readMessages(db, sessionId)
            val encoded = JSONArray()
            messages.forEach { (kind, text) -> encoded.put(org.json.JSONObject().put("kind", kind).put("text", text)) }
            prefs.edit().putString(ACTIVE_KEY, encoded.toString()).commit()
            db.setTransactionSuccessful()
            return messages
        } finally { db.endTransaction() }
    }

    @Synchronized
    fun deleteArchived(context: Context, timestamp: Long, title: String): Boolean {
        migrateLegacy(context)
        val db = writableDatabase
        val deleted = db.delete("sessions", "is_active=0 AND updated_at=? AND title=?", arrayOf(timestamp.toString(), title))
        return deleted > 0
    }

    @Synchronized
    fun deleteArchived(context: Context, timestamp: Long): Boolean {
        migrateLegacy(context)
        return writableDatabase.delete("sessions", "is_active=0 AND updated_at=?", arrayOf(timestamp.toString())) > 0
    }

    @Synchronized
    fun clearArchived(context: Context): Boolean {
        migrateLegacy(context)
        return writableDatabase.delete("sessions", "is_active=0", null) >= 0
    }

    @Synchronized
    fun clearAll(context: Context): Boolean {
        migrateLegacy(context)
        val db = writableDatabase
        db.beginTransaction()
        return try {
            db.delete("sessions", null, null)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ACTIVE_ID).remove(ACTIVE_KEY).commit()
            db.setTransactionSuccessful()
            true
        } catch (_: Exception) { false } finally { db.endTransaction() }
    }

    @Synchronized
    fun clear(context: Context) {
        migrateLegacy(context)
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("sessions", "is_active=1", null)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(ACTIVE_ID).remove(ACTIVE_KEY).commit()
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    /** Append a final live turn to its pinned conversation without changing the active chat. */
    @Synchronized
    fun appendTurnToSession(context: Context, sessionId: String, role: String, content: String): Boolean {
        val sid = sessionId.trim().take(128)
        val turn = clean(listOf(role to content)).singleOrNull() ?: return false
        if (sid.isBlank() || turn.first !in setOf("me", "ai")) return false
        migrateLegacy(context)
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (!sessionExists(db, sid)) return false
            val last = db.rawQuery(
                "SELECT role,content FROM messages WHERE session_id=? ORDER BY sort_order DESC LIMIT 1",
                arrayOf(sid)
            ).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) to cursor.getString(1) else null
            }
            if (last == turn) {
                db.setTransactionSuccessful()
                return true
            }
            val nextOrder = db.rawQuery(
                "SELECT COALESCE(MAX(sort_order),-1)+1 FROM messages WHERE session_id=?",
                arrayOf(sid)
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
            val now = System.currentTimeMillis()
            insertMessage(db, sid, turn.first, turn.second, now, nextOrder)
            val existingTitle = db.rawQuery("SELECT title FROM sessions WHERE id=?", arrayOf(sid)).use {
                if (it.moveToFirst()) it.getString(0) else "New chat"
            }
            val title = if (existingTitle == "New chat" && turn.first == "me") titleFor(readMessages(db, sid)) else existingTitle
            db.update("sessions", ContentValues().apply {
                put("title", title)
                put("updated_at", now)
            }, "id=?", arrayOf(sid))
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    fun restoreActive(context: Context, transcript: List<Pair<String, String>>) = saveActive(context, transcript)

    private fun insertSession(db: SQLiteDatabase, id: String, title: String, timestamp: Long, active: Boolean, turns: List<Pair<String, String>>) {
        db.insertWithOnConflict("sessions", null, ContentValues().apply {
            put("id", id); put("title", title); put("created_at", timestamp); put("updated_at", timestamp); put("is_active", if (active) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        val now = System.currentTimeMillis()
        turns.forEachIndexed { index, pair -> insertMessage(db, id, pair.first, pair.second, now + index, index) }
    }

    private fun insertMessage(db: SQLiteDatabase, sessionId: String, role: String, content: String, createdAt: Long, order: Int, messageId: String = UUID.randomUUID().toString()) {
        db.insert("messages", null, ContentValues().apply {
            put("id", messageId); put("session_id", sessionId); put("role", role)
            put("content", content.take(MAX_TEXT)); put("created_at", createdAt); put("sort_order", order)
        })
    }

    private fun persistStructuredMessages(sessionId: String, lines: List<OrionChatLine>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            lines.forEachIndexed { index, line ->
                val json = runCatching { line.content.toJson() }.getOrNull()?.takeIf { it.length <= 32_000 }
                val values = ContentValues().apply {
                    if (json == null) putNull("content_json") else put("content_json", json)
                }
                db.update("messages", values, "session_id=? AND sort_order=?", arrayOf(sessionId, index.toString()))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    private fun readStructuredMessages(db: SQLiteDatabase, id: String): List<OrionChatLine> {
        val result = ArrayList<OrionChatLine>()
        db.rawQuery(
            "SELECT role,content,content_json,created_at FROM messages WHERE session_id=? ORDER BY sort_order ASC",
            arrayOf(id)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val role = cursor.getString(0)
                val text = cursor.getString(1)
                val json = cursor.getString(2)
                val content = json?.let { runCatching { OrionMessageContent.fromJson(it) }.getOrNull() }
                    ?: OrionMessageContent.fromLegacy(role, text)
                val (img, shown) = decodeImage(text)
                result += OrionChatLine(cursor.getLong(3), role, shown, imageUri = img, content = if (img != null) OrionMessageContent.fromLegacy(role, shown) else content)
            }
        }
        return result
    }

    private fun readMessages(db: SQLiteDatabase, id: String): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        db.rawQuery("SELECT role,content FROM messages WHERE session_id=? ORDER BY sort_order ASC", arrayOf(id)).use { c ->
            while (c.moveToNext()) result.add(c.getString(0) to decodeImage(c.getString(1)).second)
        }
        return result
    }

    private fun readLegacyMessages(raw: String?): List<Pair<String, String>> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val role = o.optString("kind")
                val content = o.optString("text").take(MAX_TEXT)
                if ((role == "me" || role == "ai") && content.isNotBlank()) role to content else null
            }.takeLast(MAX_TURNS)
        } catch (_: Exception) { emptyList() }
    }

    private fun titleFor(turns: List<Pair<String, String>>) =
        turns.firstOrNull { it.first == "me" }?.second?.lineSequence()?.firstOrNull()?.trim()?.take(64)
            ?.ifBlank { "Conversation" } ?: "Conversation"

    private fun sessionExists(db: SQLiteDatabase, id: String): Boolean =
        db.rawQuery("SELECT 1 FROM sessions WHERE id=? LIMIT 1", arrayOf(id)).use { it.moveToFirst() }

    companion object {
        /** Messages, plus the result cards Orion made (previews, images, shell runs) so they survive closing the app. */
        internal fun persistable(kind: String, text: String): Boolean =
            text.isNotBlank() && (kind == "me" || kind == "ai" || text.startsWith(IMG_PREFIX) ||
                (kind == "note" && (text.startsWith("[PREVIEW]") || text.startsWith("[IMAGE]") || text.startsWith("[SHELL:") || text.startsWith("[CHART]") || text.startsWith("[UI]"))))

        private const val PREFS = "orion_chat_history"
        private const val ACTIVE_KEY = "active_transcript"
        private const val ARCHIVE_KEY = "archived_chats"
        private const val ACTIVE_ID = "active_session_id"
        private const val MIGRATED = "sqlite_sessions_migrated_v1"
        private const val MAX_TURNS = 4000
        /** A picture shown in the chat is stored with its message so it is still there after the app restarts. */
        internal const val IMG_PREFIX = "[IMGURI:"
        internal fun encodeLine(line: OrionChatLine): String = if (line.imageUri != null) IMG_PREFIX + line.imageUri + "]" + line.text else line.text
        internal fun decodeImage(text: String): Pair<android.net.Uri?, String> {
            if (!text.startsWith(IMG_PREFIX)) return null to text
            val end = text.indexOf(']')
            if (end < 0) return null to text
            return runCatching { android.net.Uri.parse(text.substring(IMG_PREFIX.length, end)) }.getOrNull() to text.substring(end + 1)
        }
        private const val MAX_TEXT = 60_000
        private const val MAX_CHATS = 100
        @Volatile private var instance: OrionConversationRepository? = null

        fun get(context: Context): OrionConversationRepository =
            instance ?: synchronized(this) {
                instance ?: OrionConversationRepository(context).also { instance = it }
            }

        /**
         * Robolectric creates isolated application contexts while this process singleton can
         * outlive an individual test sandbox. Reset the helper itself, not just its DB file,
         * so the next test cannot keep a Context from a previous sandbox.
         */
        @Synchronized
        internal fun resetForTests() {
            instance?.close()
            instance = null
        }
    }
}
