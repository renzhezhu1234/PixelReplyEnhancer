"""Offline verification of the Play 3202/3204 send profile, for Python 3.11+ and androguard 4.1.4."""
import argparse
from collections import Counter
import hashlib
import re
import struct
import zipfile

from androguard.core.dex import DEX
from loguru import logger

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("apk")
args = parser.parse_args()
logger.remove()
profiles = {
    "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd": 3202,
    "0139420a0a3157ba0ee12aebafe14171b3b86d9bb8b291615196db060e28a719": 3204,
}
with open(args.apk, "rb") as src:
    profile = profiles.get(hashlib.file_digest(src, "sha256").hexdigest())
if profile is None:
    raise SystemExit("Unsupported base APK")

# owner, method/field name, exact signature, static flag; no name-only fallbacks.
spec = """
M fr0/j1 a ()Z S
M fr0/j1 b ()Lfr0/f; S
M fr0/j1 e ()Lcom/tencent/mm/modelbase/s1; S
M fr0/j1 v (Ljava/lang/Class;)Lkr0/a; S
M c61/y1 u ()Ljava/lang/String; S
M fr0/l a (Lfr0/l;)Lsl/w; S
F fr0/f c [B I
F fr0/f v Lfr0/l; S
F sl/w d J I
M com/tencent/mm/plugin/messenger/foundation/h2 Rj ()Lcom/tencent/mm/storage/g9; I
M com/tencent/mm/plugin/messenger/foundation/h2 Ij ()Lcom/tencent/mm/storage/k4; I
M com/tencent/mm/storage/z3 Z4 (Ljava/lang/String;)Z S
M com/tencent/mm/storage/k4 v (Ljava/lang/String;)Lcom/tencent/mm/storage/z3; I
F ln/f2 field_username Ljava/lang/String; I
F ln/f2 field_type I I
F ln/f2 field_deleteFlag I I
F ln/f2 field_verifyFlag I I
F ln/f2 field_openImAppid Ljava/lang/String; I
M w71/s0 <init> (Ljava/lang/String;Ljava/lang/String;IILjava/lang/Object;Ljava/lang/String;)V I
F w71/s0 f J I
M com/tencent/mm/modelbase/s1 g (Lcom/tencent/mm/modelbase/n1;)Z I
"""
expected = {tuple(line.split()) for line in spec.strip().splitlines()}
edges = {"com/tencent/mm/storage/z3":"com/tencent/mm/contact/s",
         "com/tencent/mm/contact/s":"ln/f2", "w71/s0":"com/tencent/mm/modelbase/n1"}
probes = {
 ("com/tencent/mm/storage/z3","Z4","(Ljava/lang/String;)Z"): ["->R4(", "return v1", "Lc61/d2;->Z(", "return v1", "Lc61/d2;->G(", "return v1", "const/4 v2, 1", "return v2"],
 ("com/tencent/mm/storage/k4","t","(ZZ)Ljava/lang/String;"): ["type & 1!=0", "type & 32=0", "type & 8 =0", "verifyFlag & 8 =0", "deleteFlag = 0"],
 ("fr0/l","a","(Lfr0/l;)Lsl/w;"): ["monitor-enter", "->b Z", "->a Lsl/w;", "iget-object v0, v2, Lfr0/l;->a Lsl/w;", "return-object v0"],
 ("fr0/j1","l","(J)V"): ["Lfr0/f;->c [B","monitor-enter","Lfr0/l;->b(","Lfr0/f;->D()","Lfr0/f;->t(Z)","monitor-exit"],
 ("fr0/j1","m","(Ljava/lang/String;)V"): ["logoutAccount", "Lfr0/j1;->u()V", "Lfr0/l;->b("],
 ("fr0/l","b","(Lfr0/l;Lsl/w;)V"): ["monitor-enter","iput-object v6, v5, Lfr0/l;->a Lsl/w;","monitor-exit"],
 ("com/tencent/mm/storage/k4","v","(Ljava/lang/String;)Lcom/tencent/mm/storage/z3;"):
     ["from rcontact where username=", "Landroid/database/Cursor;->moveToFirst()", "->convertFrom("],
 ("w71/s0","<init>","(Ljava/lang/String;Ljava/lang/String;IILjava/lang/Object;Ljava/lang/String;)V"):
     ["Lln/d8;->t1(Ljava/lang/String;)","Lcom/tencent/mm/storage/f9;->c1(Ljava/lang/String;)","Lln/d8;->setType(I)",
      "[mergeMsgSource]", "Lcom/tencent/mm/plugin/messenger/foundation/h2;->Rj()", "Lcom/tencent/mm/storage/g9;->ac(", "Lw71/s0;->f J"],
 ("com/tencent/mm/modelbase/s1","g","(Lcom/tencent/mm/modelbase/n1;)Z"):
     ["const/4 v0, 0","Lcom/tencent/mm/modelbase/s1;->h(", "move-result v2","return v2"],
}
owners = {key[1] for key in expected} | set(edges) | set(edges.values()) | {"lq3/c4","kr0/a"}
found, hierarchy, matches, classes = Counter(), {}, Counter(), Counter()

def declared_names(data):
    _, strings, _, types = struct.unpack_from("<IIII", data, 56)
    n, elements = struct.unpack_from("<II", data, 96)
    for i in range(n):
        type_id = struct.unpack_from("<I",data,elements+32*i)[0]
        idx = struct.unpack_from("<I",data,types+4*type_id)[0]
        start = struct.unpack_from("<I",data,strings+4*idx)[0]
        while data[start]&128: start += 1
        start += 1
        yield data[start:data.index(0,start)].decode("utf-8",errors="replace")[1:-1]

with zipfile.ZipFile(args.apk) as archive:
    for path in archive.namelist():
        if not re.fullmatch(r"classes\d*\.dex",path): continue
        data = archive.read(path)
        needed = owners.intersection(declared_names(data))
        if not needed: continue
        dex = DEX(data)
        for name in needed:
            cls = dex.get_class("L"+name+";")
            classes[name] += 1
            hierarchy[name] = cls.get_superclassname()[1:-1]
            for kind, members in (("F",cls.get_fields()),("M",cls.get_methods())):
                for member in members:
                    signature = member.get_descriptor().replace(" ","")
                    key = (kind,name,member.get_name(),signature,"S" if member.get_access_flags()&8 else "I")
                    if key in expected: found[key] += 1
                    method = key[1:4]
                    if kind == "M" and method in probes:
                        code = "\n".join(i.get_name()+" "+i.get_output() for i in member.get_instructions())
                        start = 0
                        for piece in probes[method]:
                            loc = code.find(piece,start)
                            if loc < 0: raise SystemExit(f"Dataflow mismatch: {method} / {piece}")
                            start = loc + len(piece)
                        matches[method] += 1
if any(classes[key] != 1 for key in owners): raise SystemExit("Class missing/duplicate")
if any(found[key] != 1 for key in expected): raise SystemExit("Member mismatch: "+str(expected-found.keys()))
if any(hierarchy[a] != b for a,b in edges.items()): raise SystemExit("Unsupported class hierarchy")
if any(matches[key] != 1 for key in probes): raise SystemExit("Instruction probe missing/duplicate")
print(f"PASS: Play {profile} SHA-256, {len(owners)} distinct classes, {len(expected)} typed members, "
      f"{len(edges)} hierarchy edges, {len(probes)} account/recipient/constructor/queue instruction sequences.")
