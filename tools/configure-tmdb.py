"""Install a private TMDB read token on the paired Sony, without command-line secrets."""
import argparse
import json
from pathlib import Path
import re
import struct
import subprocess
import time

parser = argparse.ArgumentParser()
parser.add_argument("--tv", required=True)
parser.add_argument("--port", default="5037")
parser.add_argument("--file", type=Path, default=Path.home()/".config/easyhome/tmdb-token.txt")
parser.add_argument("--off", action="store_true")
args = parser.parse_args()
token = ""
if not args.off:
    token = args.file.read_text(encoding="utf-8-sig").strip().removeprefix("Bearer ").strip()
    if not re.fullmatch(r"[a-zA-Z0-9_-]+\.[a-zA-Z0-9_-]+\.[a-zA-Z0-9_-]+", token):
        raise SystemExit("Expected a TMDB read access token")
raw = json.dumps({"token":token}).encode()
adb = ["adb","-P",args.port,"-s",args.tv,"shell","-T","content"]
uri = "content://com.aiyakuaile.easyhome.setup"
result = subprocess.run(adb+["write","--uri",uri+"/art"], input=struct.pack(">H",len(raw))+raw,
                        capture_output=True, timeout=10, check=True)
if result.stderr or b"Error" in result.stdout:
    raise SystemExit("Token write failed")
time.sleep(1)
status = subprocess.check_output(adb+["call","--uri",uri,"--method","status"],timeout=10)
if (b"art=false" if args.off else b"art=true") not in status:
    raise SystemExit("Missing configuration")
print("TMDB disabled" if args.off else "TMDB enabled")
