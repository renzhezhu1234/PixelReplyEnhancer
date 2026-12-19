"""Verify the Android Auto reply findings in a locally supplied Play 3202 or 3204 base APK.

Usage: python tools/audit_reply.py path/to/base.apk path/to/build-tools/36.0.0/dexdump
Requires Python 3.8+ and Android SDK Build Tools. Reads files only, never contacts a phone.
"""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile


EXPECTED_SHA256 = {
    "098fa3574e188a8b36bf85cef67db1fb312675a7fb94992052ebeca413ec4bcd",  # 3202
    "0139420a0a3157ba0ee12aebafe14171b3b86d9bb8b291615196db060e28a719",  # 3204
}

# Methods and fragments from the exact inspected classes12 DEX. Order matters.
# Finding these fragments in an unrelated method would not establish these results.
CAR_BUILDER = b"bu1.a.a:(Ljava/lang/String;Ljava/lang/String;)La3/r0;"
CAR_RECEIVER = (b"com.tencent.mm.plugin.auto.service.MMAutoMessageReplyReceiver.onReceive:"
                b"(Landroid/content/Context;Landroid/content/Intent;)V")
LIGHT_PUSH = (b"com.tencent.mm.booter.notification.e0.f:"
              b"(JLjava/lang/String;Ljava/lang/String;Ljava/lang/String;"
              b"Ljava/lang/String;Ljava/util/Map;Lle5/k4;)V")
SITES = {
    CAR_BUILDER: [b'"key_username"', b'#int 134217728', b'"com.tencent.mm.permission.MM_AUTO_REPLY_MESSAGE"',
                  b'putExtra:', b'.hashCode:()I', b'Loq/f0;.b:(I)I', b'.getBroadcast:'],
    CAR_RECEIVER: [b'"key_voice_reply_text"', b'.getCharSequence:', b'.toString:()Ljava/lang/String;',
                   b'filled-new-array {v10, v1}', b'"username %s reply %s"', b'Lcom/tencent/mars/xlog/Log;.i:'],
    LIGHT_PUSH: [b'"Main_User"', b'"talkerCount"', b'"Intro_Is_Muti_Talker"', b'.getActivity:',
                 b'Lwn/a;.o:Ljava/lang/String;', b'Lcom/tencent/mm/booter/notification/NotificationItem;.<init>:'],
}


def sha256(path):
    digest = hashlib.sha256()
    with path.open('rb') as fp:
        for chunk in iter(lambda: fp.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def verify_sites(executable, apk):
    # Extract only the one bounded, known member, under a fixed temporary filename.
    with tempfile.TemporaryDirectory() as tmp, zipfile.ZipFile(apk) as archive:
        dex = Path(tmp) / 'classes12.dex'
        dex.write_bytes(archive.read('classes12.dex'))
        positions = dict.fromkeys(SITES, 0)
        method = None
        header = re.compile(rb'\|\[[0-9a-f]+\] (\S+)')
        with subprocess.Popen([str(executable.resolve()), '-d', str(dex)], stdout=subprocess.PIPE) as proc:
            for line in proc.stdout:
                if b'|[' in line:
                    match = header.search(line)
                    method = match.group(1) if match else None
                if method in SITES:
                    position = positions[method]
                    if position < len(SITES[method]) and SITES[method][position] in line:
                        positions[method] = position + 1
            if proc.wait():
                raise ValueError('dexdump failed')
    return all(positions[name] == len(sites) for name, sites in SITES.items())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('base_apk', type=Path)
    parser.add_argument('dexdump', type=Path)
    args = parser.parse_args()
    if sha256(args.base_apk) not in EXPECTED_SHA256:
        raise SystemExit('Unrecognized base APK. Reply remains disabled.')
    if not verify_sites(args.dexdump, args.base_apk):
        raise SystemExit('Could not reproduce the inspected sites. Reply remains disabled.')
    print('Verified 3 call sites in the pinned base APK. The native car receiver supplies')
    print('the reply text to its logger. The module does not use this native car receiver.')


if __name__ == '__main__':
    main()
