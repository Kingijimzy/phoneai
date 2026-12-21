# Orion character: third-party pieces

- three.js (MIT) and @pixiv/three-vrm 3.4.2 (MIT), bundled into character.js.
- model.vrm: "VRM1_Constraint_Twist_Sample" by pixiv Inc., from github.com/pixiv/three-vrm (examples/models).
  Licensed under the VRM Public License 1.0 (https://vrm.dev/licenses/1.0/). Redistribution is allowed with this notice.
  Replace it by importing your own .vrm: it is served in place of this file when found at files/orion_character/user.vrm.

## Motion capture
Body animation clips (idle, listening, talking, thinking, nod, shrug, wave, laugh) are Mixamo (Adobe) motion-capture animations on the Y Bot skeleton, retargeted to the VRM humanoid by character-web/tools/fbx2clips.mjs and bundled in character.js. Mixamo content is free for use in apps and projects; it may not be redistributed as standalone animation files.
Additional clips (idle, talking hands, fold arms, shake no, nod yes, rail call, interact) are from the Quaternius Universal Animation Library (CC0 1.0, https://quaternius.itch.io/universal-animation-library), taken as VRM Animation files from the public VTube Pro asset library; only those CC0-sourced clips were used, none of its code.
