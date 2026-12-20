import re
p = "src/styles.css"
s = open(p).read()
a = s.index(".chat-top{")
b = s.index(".recline{")
new = '''/* ---------- chat: WhatsApp pattern, own doodle wallpaper ---------- */
html[data-theme="dark"]{--wa-bg:#0B141A;--wa-doodle:rgba(233,237,239,.062);--wa-head:#1F2C34;--wa-in:#202C33;--wa-out:#005C4B;--wa-txt:#E9EDEF;--wa-sub:#8696A0;--wa-time:#8696A0;--wa-chip:#182229;--wa-chip-txt:#8696A0;--wa-icon:#AEBAC1;--wa-field:#2A3942;--wa-tick:#53BDEB;--wa-send:#00A884}
html[data-theme="light"]{--wa-bg:#EFEAE2;--wa-doodle:rgba(84,101,111,.115);--wa-head:#F0F2F5;--wa-in:#FFFFFF;--wa-out:#D9FDD3;--wa-txt:#111B21;--wa-sub:#667781;--wa-time:#667781;--wa-chip:#FFFFFF;--wa-chip-txt:#54656F;--wa-icon:#54656F;--wa-field:#FFFFFF;--wa-tick:#53BDEB;--wa-send:#00A884}
#scrChat{position:relative;background:var(--wa-bg)}
#scrChat::before{content:"";position:absolute;inset:0;z-index:0;pointer-events:none;background:var(--wa-doodle);
  -webkit-mask-image:url(/doodle.svg);mask-image:url(/doodle.svg);
  -webkit-mask-repeat:repeat;mask-repeat:repeat;
  -webkit-mask-size:340px 340px;mask-size:340px 340px}
.chat-top{display:flex;align-items:center;gap:8px;padding:7px 8px;min-height:56px;background:var(--wa-head);position:sticky;top:0;z-index:3;border:0}
.chat-top .iconbtn{color:var(--wa-icon)}
.chat-av{width:38px;height:38px;border-radius:50%;flex:none;display:grid;place-items:center;font-size:15px;font-weight:600;color:#fff;background:linear-gradient(140deg,#6E8BFF,#2F5BFF)}
.chat-title{flex:1;min-width:0;text-align:start;cursor:pointer}
.chat-title b{font-size:16.5px;font-weight:600;line-height:1.28;display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:var(--wa-txt)}
.chat-title small{font-size:12.5px;color:var(--wa-sub);display:block;line-height:1.35}
.msgs{flex:1;overflow-y:auto;padding:10px 8px 8px;display:flex;flex-direction:column;gap:2px;background:transparent;position:relative;z-index:1}
.daychip{align-self:center;font-size:12.5px;font-weight:500;color:var(--wa-chip-txt);background:var(--wa-chip);padding:5px 12px;border-radius:7px;margin:10px 0;box-shadow:0 1px .5px rgba(0,0,0,.13)}
.msg{max-width:85%;padding:5px 8px 6px 9px;font-size:15.5px;line-height:1.42;position:relative;word-break:break-word;box-shadow:0 1px .5px rgba(0,0,0,.13);border-radius:8px}
.msg.them{align-self:flex-start;background:var(--wa-in);color:var(--wa-txt);border-start-start-radius:0}
.msg.me{align-self:flex-end;background:var(--wa-out);color:var(--wa-txt);border-start-end-radius:0}
.msg.them::after{content:"";position:absolute;top:0;right:-8px;width:9px;height:12px;background:var(--wa-in);clip-path:polygon(0 0,100% 0,0 100%)}
.msg.me::after{content:"";position:absolute;top:0;left:-8px;width:9px;height:12px;background:var(--wa-out);clip-path:polygon(0 0,100% 0,100% 100%)}
.msg .t{display:flex;justify-content:flex-end;align-items:center;gap:4px;font-size:11px;font-weight:400;color:var(--wa-time);margin-top:2px;line-height:1.25;white-space:nowrap}
.msg .ticks{font-size:11px;letter-spacing:.5px}
.msg.me .ticks{color:var(--wa-tick)}
.msg img,.msg video{max-width:100%;border-radius:6px;display:block;margin-bottom:3px}
.msg audio{width:220px;max-width:100%;height:36px;margin-bottom:2px}
.composer{display:flex;align-items:center;gap:6px;padding:6px 6px calc(6px + env(safe-area-inset-bottom));background:var(--wa-head);position:sticky;bottom:0;z-index:3;border:0}
#textInput{flex:1;background:var(--wa-field);border:0;border-radius:22px;padding:10px 14px;color:var(--wa-txt);font-size:15.5px;font-family:inherit;outline:none;min-width:0;line-height:1.4}
#textInput::placeholder{color:var(--wa-sub)}
.cbtn{flex:none;width:40px;height:40px;border-radius:50%;border:0;background:transparent;color:var(--wa-icon);cursor:pointer;display:grid;place-items:center}
.cbtn.send,.cbtn.mic{background:var(--wa-send);color:#fff}
.composer.empty .cbtn.send{display:none}
.composer:not(.empty) .cbtn.mic{display:none}
'''
s = s[:a] + new + s[b:]
open(p, "w").write(s)
print("chat css replaced; wa tokens:", s.count("--wa-out"))
