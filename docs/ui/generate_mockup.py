from PIL import Image, ImageDraw, ImageFont

S = 2
def D(v): return int(round(v*S))

BG=0x080808; PANEL=0x141414; PANEL2=0x202020; PANEL3=0x292929
LINE=0x343434; LINE_STRONG=0x484848
TEXT=0xF5F5F5; TEXT2=0xD0D0D0; MUTED=0x999999
SILVER=0xBFC5CC; DANGER=0xE98291; WARN=0xE7BD7B
BACK=0x101010

def rgb(h): return ((h>>16)&255,(h>>8)&255,h&255)
def lin(c):
    c/=255
    return c/12.92 if c<=0.04045 else ((c+0.055)/1.055)**2.4
def L(h):
    r,g,b=rgb(h); return 0.2126*lin(r)+0.7152*lin(g)+0.0722*lin(b)
def ratio(a,b):
    la,lb=L(a),L(b); hi,lo=max(la,lb),min(la,lb); return (hi+0.05)/(lo+0.05)

def f(sz): return ImageFont.truetype("/tmp/mono.ttf", max(8,D(sz)))
F_BODY=f(13.5); F_SMALL=f(11.5); F_LABEL=f(10); F_H=f(15); F_CODE=f(10.5); F_TITLE=f(16)

# ---- dp canvas ----
W_DP=1080; H_DP=1370
im=Image.new("RGB",(D(W_DP),D(H_DP)),rgb(BACK)); d=ImageDraw.Draw(im)

def text(x,y,s,font,color,anchor="la"): d.text((D(x),D(y)),s,font=font,fill=rgb(color),anchor=anchor)
def wrap(s,font,maxw):
    out=[];cur=""
    for w in s.split(" "):
        t=(cur+" "+w).strip()
        if d.textlength(t,font=font)/S<=maxw: cur=t
        else:
            if cur: out.append(cur)
            cur=w
    if cur: out.append(cur)
    return out
def para(x,y,s,font,color,maxw,lh):
    ls=wrap(s,font,maxw)
    for i,ln in enumerate(ls): text(x,y+i*lh,ln,font,color)
    return y+len(ls)*lh
def panel(x,y,w,h,fill,outline=None,r=2):
    d.rounded_rectangle([D(x),D(y),D(x+w),D(y+h)],radius=D(r),fill=rgb(fill),
        outline=rgb(outline) if outline is not None else None,width=2 if outline else 0)
def hline(x,y,w,c): d.rectangle([D(x),D(y),D(x+w),D(y)+1],fill=rgb(c))

PW,PH=390,844
def frame(x,y,label,sub):
    text(x,y-46,label,F_TITLE,TEXT)
    text(x+d.textlength(label,font=F_TITLE)/S+14,y-42,sub,F_LABEL,MUTED)
    d.rounded_rectangle([D(x),D(y),D(x+PW),D(y+PH)],radius=D(16),fill=rgb(BG),outline=rgb(LINE),width=2)

def chrome(x,y,title,meta_right):
    text(x+14,y+10,"9:41",F_LABEL,MUTED)
    text(x+PW-14,y+10,"▮▮▮ 84%",F_LABEL,MUTED,anchor="ra")
    hline(x,y+30,PW,LINE)
    text(x+14,y+40,title,F_H,TEXT)
    if meta_right: text(x+PW-14,y+44,meta_right,F_LABEL,SILVER,anchor="ra")
    hline(x,y+66,PW,LINE)

def composer(x,y,label,accent=False):
    panel(x+10,y,PW-20,42,PANEL2,LINE_STRONG if accent else LINE,r=8 if accent else 6)
    text(x+22,y+12,label,F_SMALL,MUTED)
    if accent:
        panel(x+PW-100,y+8,36,26,PANEL3,r=6)
        text(x+PW-82,y+14,"⌘",F_SMALL,MUTED,anchor="ma")
        panel(x+PW-54,y+8,36,26,SILVER,r=6)
        text(x+PW-36,y+14,"↑",F_SMALL,BG,anchor="ma")
    else:
        panel(x+PW-50,y+8,34,26,PANEL3,r=4)
        text(x+PW-33,y+14,"↑",F_SMALL,MUTED,anchor="ma")

# ================= FRAME A: TODAY =================
AX,AY=60,150
frame(AX,AY,"TODAY","flat transcript, code collapsed")
chrome(AX,AY,"Orion","● live")
gx=AX+12; tx=AX+26; mw=PW-56; y=AY+82

text(gx,y,">",F_BODY,SILVER); text(tx,y,"why did the build fail?",F_BODY,TEXT); y+=34

ph=200
panel(AX+8,y,PW-16,ph,PANEL,None)
text(gx,y+10,"◆",F_BODY,SILVER)
yy=para(tx,y+10,'The unit tests failed. OrionDelegationTest asserts "your call" but the prompt now says "TEAM (evidence)", so the assertion is stale.',F_SMALL,TEXT2,mw,19)
yy+=12
text(tx,yy,"▣ Code · kotlin · 42 lines — open the card",F_SMALL,MUTED); yy+=22
text(tx,yy,"$ dev_shell   ok",F_SMALL,MUTED)
y+=ph+16

text(gx,y,">",F_BODY,SILVER); text(tx,y,"fix it",F_BODY,TEXT); y+=30

d.rounded_rectangle([D(AX+8),D(y),D(AX+PW-8),D(y+54)],radius=D(2),outline=rgb(DANGER),width=2)
text(AX+18,y+8,"! assistant surface = 1.09:1",F_LABEL,DANGER)
text(AX+18,y+28,"  WCAG floor for a surface: 3:1",F_LABEL,MUTED)
composer(AX,AY+PH-56,"Message Orion…")

# ================= FRAME B: PROPOSED =================
BX,BY=560,150
frame(BX,BY,"PROPOSED","grouped turns, live code, honest chrome")
text(BX+14,BY+10,"9:41",F_LABEL,MUTED)
text(BX+PW-14,BY+10,"▮▮▮ 84%",F_LABEL,MUTED,anchor="ra")
hline(BX,BY+30,PW,LINE)
text(BX+14,BY+38,"Orion",F_H,TEXT)
text(BX+64,BY+43,"claude-sonnet · 12k ctx",F_LABEL,MUTED)
text(BX+PW-14,BY+43,"● live",F_LABEL,SILVER,anchor="ra")
hline(BX,BY+66,PW,LINE)
y=BY+84

gx=BX+12; tx=BX+26; mw=PW-56
text(gx,y,">",F_BODY,SILVER); text(tx,y,"why did the build fail?",F_BODY,TEXT); y+=20
text(tx,y,"9:41",F_LABEL,MUTED); y+=28

# assistant turn
turn_top=y
d.rectangle([D(BX+12),D(turn_top),D(BX+13),D(turn_top+300)],fill=rgb(SILVER))
text(tx-4,turn_top,"◆",F_BODY,SILVER)
yy=para(tx,turn_top+4,"Tests failed on a stale assertion, not on broken code.",F_BODY,TEXT,mw,21)
yy+=12

cy=yy
panel(tx,cy,mw,124,PANEL2,LINE,r=4)
text(tx+10,cy+7,"kotlin",F_LABEL,SILVER)
text(tx+mw-10,cy+7,"test",F_LABEL,MUTED,anchor="ra")
hline(tx,cy+24,mw,LINE)
code=[("val n = note(4, solo, 0, 3, 0, 0)",TEXT2),
      ("assertTrue(n.contains(\"round 4\"))",TEXT2),
      ("assertTrue(n.contains(\"your call\")) // stale",DANGER),
      ("assertTrue(n.contains(\"TEAM (evidence)\"))",TEXT2)]
for i,(ln,c) in enumerate(code): text(tx+10,cy+30+i*18,ln,F_CODE,c)
hline(tx,cy+104,mw,LINE)
text(tx+10,cy+108,"▾ 38 more lines",F_LABEL,MUTED)
text(tx+mw-10,cy+108,"copy",F_LABEL,MUTED,anchor="ra")
yy=cy+124+12

panel(tx,yy,mw,24,BG,LINE,r=3)
text(tx+10,yy+6,"$",F_SMALL,SILVER)
text(tx+24,yy+6,"dev_shell",F_SMALL,SILVER)
text(tx+104,yy+6,"1.2s · ok",F_LABEL,MUTED)
text(tx+mw-10,yy+6,"▸",F_LABEL,MUTED,anchor="ra")
yy+=24+14

s="Replacing the assertion now"
text(tx,yy,s,F_BODY,TEXT)
cw=d.textlength(s,font=F_BODY)/S
d.rectangle([D(tx+cw+3),D(yy+2),D(tx+cw+9),D(yy+17)],fill=rgb(SILVER))
yy+=30
text(tx,yy,"9:42 · 214 tok · 1 tool",F_LABEL,MUTED)
composer(BX,BY+PH-56,"Message Orion…",accent=True)

# ================= bottom strip =================
sy=AY+PH+38
text(60,sy,"DESIGN TOKENS — palette unchanged; the fix is hierarchy and contrast, not new colour",F_SMALL,TEXT)
sy+=24
rows=[("assistant surface","PANEL #141414 on BG #080808",ratio(PANEL,BG),"replace: 1px SILVER rule + BG",False),
      ("assistant body","TEXT #F5F5F5 on BG #080808",ratio(TEXT,BG),"keep",True),
      ("code on card","TEXT_SECONDARY #D0D0D0 on PANEL2 #202020",ratio(TEXT2,PANEL2),"keep",True),
      ("meta / time","MUTED #999999 on BG #080808",ratio(MUTED,BG),"keep",True),
      ("speaker mark","SILVER #BFC5CC on BG #080808",ratio(SILVER,BG),"keep",True)]
for name,spec,r_,note,ok in rows:
    text(60,sy,name,F_LABEL,MUTED)
    text(200,sy,spec,F_LABEL,TEXT2)
    text(560,sy,f"{r_:.2f}:1",F_LABEL,SILVER if r_>=3 else DANGER)
    text(640,sy,note,F_LABEL,TEXT2 if ok else DANGER)
    sy+=19

sy+=18
text(60,sy,"STRUCTURE — one block list, two renderers",F_SMALL,TEXT)
sy+=22
for n in [
 "OrionPresentation: Prose · Heading · List · Quote · Rule · Code(lang, lines, preview) · Table · Tool · Status · Error",
 "Code stops collapsing to a single line — language and a 4-line preview are visible before you tap anything.",
 "A turn is one thing: one gutter mark, one left rule, tighter leading inside, meta only at the end.",
 "Tool calls get their own row (name · duration · outcome) instead of being prose you have to parse as a sentence.",
 "Streaming is a caret inside the text, so working looks like writing, not a spinner that replaces it.",
]:
    text(60,sy,"· "+n,F_LABEL,TEXT2); sy+=18

im.save("/root/pa/docs/ui/chat-upgrade-mockup.png")
print("saved",im.size,"dp",W_DP,H_DP)
for name,spec,r_,note,ok in rows: print(f"  {name:18s} {r_:.2f}:1")
