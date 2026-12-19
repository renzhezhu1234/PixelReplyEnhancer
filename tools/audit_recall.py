"""Confirm the pinned recall interface on a local sample. Requires androguard==4.1.4."""
import argparse
import hashlib
import re
import struct
import zipfile

from androguard.core.dex import DEX
from loguru import logger

logger.remove()
parser = argparse.ArgumentParser()
parser.add_argument("apk", help="Base APK, already verified with Android apksigner")
args = parser.parse_args()
expected_hashes = {
    "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd",  # 3202
    "0139420a0a3157ba0ee12aebafe14171b3b86d9bb8b291615196db060e28a719",  # 3204
}
with open(args.apk, "rb") as input_file:
    if hashlib.file_digest(input_file, "sha256").hexdigest() not in expected_hashes:
        raise SystemExit("Unsupported base SHA-256")

target = ("Lc61/t;", "c", "(Ljava/lang/String;JLcom/tencent/mm/modelbase/p0;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V")
expected = {target, ("Lfr0/j1;","v","(Ljava/lang/Class;)Lkr0/a;"),
            ("Lcom/tencent/mm/plugin/messenger/foundation/h2;","Rj","()Lcom/tencent/mm/storage/g9;"),
            ("Lcom/tencent/mm/storage/g9;","k4","(Ljava/lang/String;J)Lcom/tencent/mm/storage/f9;")}
getters = {"getMsgId": ("()J","field_msgId"), "I0": ("()J","field_msgSvrId"),
           "D0": ("()I","field_isSend"), "P0": ("()Ljava/lang/String;","field_talker")}
expected.update(("Lln/d8;", name, spec[0]) for name,spec in getters.items())
owners = {key[0] for key in expected}
literal = "doRevokeMsg xmlSrvMsgId=%d talker=%s isGet=%s"
counts = dict.fromkeys(expected, 0)
hits = []
with zipfile.ZipFile(args.apk) as apk:
    for name in apk.namelist():
        if not re.fullmatch(r"classes(?:\d+)?\.dex", name): continue
        data = apk.read(name)
        marker = literal.encode() in data
        if not marker and not any((owner+"\0").encode() in data for owner in owners): continue
        dex = DEX(data)
        index = dex.get_strings().index(literal) if marker else None
        for cls in dex.get_classes():
            if not marker and cls.get_name() not in owners: continue
            for method in cls.get_methods():
                key = (cls.get_name(),method.get_name(),method.get_descriptor().replace(" ",""))
                if key in counts:
                    counts[key] += 1
                    if key[0]=="Lln/d8;":
                        ins = list(method.get_instructions())
                        if len(ins)!=2 or ("->"+getters[key[1]][1]+" ") not in ins[0].get_output():
                            raise SystemExit("Unexpected getter body: "+key[1])
                if index is None or not method.get_code(): continue
                code = method.get_code().get_bc().get_raw()
                short = index < 65536 and struct.pack("<H",index) in code
                if not short and struct.pack("<I",index) not in code: continue
                if any(i.get_name().startswith("const-string") and literal in i.get_output()
                       for i in method.get_instructions()):
                    hits.append(key)
if hits != [target] or any(count != 1 for count in counts.values()):
    raise SystemExit("Missing, ambiguous or changed recall interface")
print("PASS: exact base hash, unique recall literal user and all 8 typed methods; four row getters verified")
