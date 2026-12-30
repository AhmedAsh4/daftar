import lib; from lib import *
adb("root"); time.sleep(4); adb("wait-for-device"); adb("logcat", "-b", "all", "-c")
def got(tag, r): time.sleep(5); log("==", tag, "->", r.strip()); log("  ", sh("content query --uri content://sms --projection address:body").strip()[-500:])
got("send", adb("emu", "sms", "send", "19123", "hello plain"))
got("arabic send", adb("emu", "sms", "send", "19123", "خصم جم"))
got("known", adb("emu", "sms", "pdu", "07911326040000F0040B911346610089F60000208062917314080CC8F71D14969741F977FD07"))
b = _gsm7 = lib._gsm7("CA-Egypt"); ts = lib._bcd(sh("date +%y%m%d%H%M%S").strip()) + "80"; ud = "hello".encode("utf-16-be").hex().upper()
for tag, sca in (("no centre", "00"), ("centre", "07911326040000F0")):
    for oan, oa in (("alpha", "0ED0" + b), ("number", "05819121F3")):
        got(f"{tag} {oan}", adb("emu", "sms", "pdu", sca + "04" + oa + "0008" + ts + "%02X" % (len(ud) // 2) + ud))
log(adb("logcat", "-b", "radio", "-d")[-200000:].count("SMS")); log("\n".join(l for l in adb("logcat", "-b", "radio", "-d").splitlines() if re.search(r"(?i)NEW_SMS|CMT|InboundSms|bad pdu|invalid", l))[-6000:])
