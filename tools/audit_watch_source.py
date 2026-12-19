"""Verify notification publication paths in the pinned Play 3202 and 3204 base APKs."""
import argparse
import hashlib
import zipfile
import re
import struct

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
parser = argparse.ArgumentParser()
parser.add_argument("apk")
apk = parser.parse_args().apk
profiles = {
    "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd": 3202,
    "0139420a0a3157ba0ee12aebafe14171b3b86d9bb8b291615196db060e28a719": 3204,
}
with open(apk, "rb") as file:
    profile = profiles.get(hashlib.file_digest(file, "sha256").hexdigest())
if profile is None:
    raise SystemExit("Unsupported base APK")

prefix = "Lcom/tencent/mm/booter/notification/"
row = "Lcom/tencent/mm/storage/f9;"
item = prefix + "NotificationItem;"
deal = prefix + "x;"
maker = prefix + "m0;"
app = "Landroid/app/Notification;"
build_signature = f"({row}JZZLjava/lang/String;ILjava/lang/String;Ljava/lang/String;Landroid/content/Intent;Z)V"
checks = {
    (deal, "d", f"({deal}Ljava/lang/String;Ljava/lang/String;IIZ)V"):
        ["jacks dealNotify", "Lln/d8;->I0()J", maker + "->a("],
    (maker, "a", build_signature):
        ["isRevokeMessage:%b", "notification_msg_id", "Chat_User", "Main_User",
         "talkerCount", "Intro_Is_Muti_Talker", "nofification_type", "new_msg_nofification",
         "Lcom/tencent/mm/ui/chatting/variants/ChattingMainUI;",
         "Landroid/content/Intent;->setClass(", "Landroid/app/PendingIntent;->getActivity(",
         "Lwn/a;->d Landroid/app/PendingIntent;", prefix + "e0;->b(", item + "-><init>("],
    (item, "<init>", f"(ILjava/lang/String;{app}ZI)V"):
        [item+"->d I", item+"->h Ljava/lang/String;", item+"->f "+app],
    (item, "a", "(Landroid/content/Context;)V"): [item+"->d I", item+"->f "+app, "La3/n1;->c("],
    ("La3/n1;", "c", "(I"+app+")V"):
        ["Landroid/app/NotificationManager;->notify(Ljava/lang/String; I Landroid/app/Notification;)V"],
}
host = prefix + "e0;"
light_signature = "(J" + "Ljava/lang/String;"*4 + "Ljava/util/Map;Lle5/k4;)V"
checks.update({
    ("Lw71/g0;", "onGYNetEnd", "(IIILjava/lang/String;Lcom/tencent/mm/network/y0;[B)V"):
        ["Lle5/k4;->r J", "Lle5/k4;->e Lle5/t26;", "Lw71/g0;->I("],
    ("Lw71/g0;", "I", "(JLjava/lang/String;Ljava/lang/String;Ljava/util/Map;Lle5/k4;)V"):
        ["Lcom/tencent/mm/booter/notification/e0;->f("],
    (host, "f", light_signature): ["notifyForLightPush", "pureIntent", "Lun/w;->g(",
        "Main_User", "MainUI_User_Last_Msg_Type", "MainUI_FromFinderNotification",
        "talkerCount", "Intro_Is_Muti_Talker", "nofification_type", "new_msg_nofification",
        "Landroid/app/PendingIntent;->getActivity(", item+"->i J", host+"->a("],
    (host, "a", "("+item+"Lyn/z;)I"): [prefix+"a;->a("],
    (prefix+"a;", "a", "("+item+"Lyn/z;)I"): [item+"->d I", "Lxn/g;->i(", item+"->a(Landroid/content/Context;)V"],
    ("Lun/w;", "g", "(Landroid/content/Intent;Ljava/lang/String;)V"): ["MainUI_User_Last_Msg_BgNotify_From"],
    (row, "getType", "()I"): ["Lln/d8;->getType()I"],
    ("Lc61/t;", "c", "(Ljava/lang/String;JLcom/tencent/mm/modelbase/p0;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V"):
       ["Lle5/k4;->e Lle5/t26;", "Lle5/k4;->f Lle5/t26;", "Lle5/k4;->r J", "Lyb1/j1;->g(",
        "->field_fromUserName ", "->field_toUserName ", "->field_newMsgId "],
    ("Lyb1/j1;", "g", "(Lle5/t26;)Ljava/lang/String;"): [],
    ("Lc61/y1;", "u", "()Ljava/lang/String;"): [],
})
fields = {
    "Lle5/k4;": {"g":"I", "r":"J", "e":"Lle5/t26;", "f":"Lle5/t26;"},
    "Lyn/z;": {"c":"Lyn/d;"}, "Lyn/d;": {"a":"Landroid/content/Intent;"},
    item: {"i":"J", "d":"I", "h":"Ljava/lang/String;", "f":app},
}
static_methods = {(deal, "d"), ("Lun/w;", "g"), ("Lyb1/j1;", "g"), ("Lc61/y1;", "u")}
wanted = set(fields) | {key[0] for key in checks}
found = set()
with zipfile.ZipFile(apk) as archive:
    for n in archive.namelist():
        if not re.fullmatch(r"classes\d*\.dex",n): continue
        raw = archive.read(n)
        if not any((x+"\0").encode() in raw for x in wanted): continue
        # Only parse bytecode from DEX files that *define* a target class.
        _,so,_,to=struct.unpack_from("<IIII",raw,56)
        nc,co=struct.unpack_from("<II",raw,96)
        names=set()
        for i in range(nc):
            t=struct.unpack_from("<I",raw,co+32*i)[0]
            string_id=struct.unpack_from("<I",raw,to+4*t)[0]
            p=struct.unpack_from("<I",raw,so+4*string_id)[0]
            while raw[p]&128: p+=1
            names.add(raw[p+1:raw.index(0,p+1)])
        owners={k for k in wanted if k.encode() in names}
        if not owners: continue
        if found & owners: raise SystemExit("Duplicate class definition")
        found.update(owners)
        dex=DEX(raw)
        for owner in owners:
            cls=dex.get_class(owner)
            for name,desc in fields.get(owner,{}).items():
                matches=[v for v in cls.get_fields() if v.get_name()==name and v.get_descriptor()==desc
                         and not (v.get_access_flags() & 8)]
                if len(matches)!=1:raise SystemExit("Missing or ambiguous declared field: "+owner+name)
            for (target,name,signature),markers in checks.items():
                if owner!=target: continue
                methods=[m for m in cls.get_methods() if m.get_name()==name and m.get_descriptor().replace(" ","")==signature]
                if len(methods)!=1: raise SystemExit("Missing or ambiguous declared method: "+owner+name)
                if bool(methods[0].get_access_flags() & 8) != ((owner, name) in static_methods):
                    raise SystemExit("Method static flag mismatch: "+owner+name)
                body="\n".join(ins.get_output() for ins in methods[0].get_instructions())
                for marker in markers:
                    if marker not in body: raise SystemExit("Missing edge or field: "+marker)
if found!=wanted:raise SystemExit("A required class is missing")
print(f"PASS: Play {profile}, {len(checks)} typed methods from both producers / publication chain "
      f"and {sum(map(len, fields.values()))} declared instance fields")


