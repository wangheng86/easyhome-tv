"""Provision a single trusted TV/box pair via authenticated USB or network ADB."""
import argparse
import base64
import ipaddress
import json
import secrets
import struct
import subprocess
import time

parser = argparse.ArgumentParser()
parser.add_argument("--port", default="5037")
parser.add_argument("--tv", required=True, help="Sony ADB serial")
parser.add_argument("--box", required=True, help="Xiaomi ADB serial")
parser.add_argument("--tv-ip", type=ipaddress.IPv4Address, required=True)
parser.add_argument("--box-ip", type=ipaddress.IPv4Address, required=True)
parser.add_argument("--off", action="store_true")
args = parser.parse_args()
if args.tv == args.box or args.tv_ip == args.box_ip:
    parser.error("Choose two different devices")
for ip in (args.tv_ip, args.box_ip):
    if not any(ip in ipaddress.ip_network(net) for net in ("192.168.0.0/16","10.0.0.0/8","172.16.0.0/12")):
        parser.error("Use LAN addresses only")

key = base64.b64encode(secrets.token_bytes(32)).decode()
devices = [(args.box,"easybridge",args.tv_ip), (args.tv,"easyhome",args.box_ip)]

def adb(serial, *params, data=None):
    return subprocess.run(["adb","-P",args.port,"-s",serial,"shell","-T","content",*params],
                          input=data, capture_output=True, timeout=12, check=True).stdout.decode()

def status(serial, package):
    return adb(serial,"call","--uri",f"content://com.aiyakuaile.{package}.setup","--method","status")

for serial, package, _ in devices:
    if "paired=" not in status(serial,package):
        raise SystemExit(f"Setup provider unavailable on {serial}")
for serial, package, peer in devices:
    path = "off" if args.off else "pair"
    raw = json.dumps({} if args.off else {"key":key,"ip":str(peer)}).encode()
    adb(serial,"write","--uri",f"content://com.aiyakuaile.{package}.setup/{path}",
        data=struct.pack(">H",len(raw))+raw)
    time.sleep(0.6)
    result = status(serial,package)
    if ("paired=false" if args.off else "paired=true") not in result:
        raise SystemExit(f"Provisioning failed on {serial}")
    print(package, "off" if args.off else "configured")
