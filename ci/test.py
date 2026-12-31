"""Runs the real widget on an emulator's home screen and checks that it follows the battery."""
import re, subprocess, sys, time, os
PKG = "com.catstorm.batteryring"
os.makedirs("shots", exist_ok=True)

def sh(*a):
    return subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout

def dump():
    sh("uiautomator", "dump", "/sdcard/u.xml")
    return sh("cat", "/sdcard/u.xml")

def shot(name):
    with open(f"shots/{name}.png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)

def tap(pattern, tries=10):
    for _ in range(tries):
        for node in re.findall(r"<node [^>]*>", dump()):
            if re.search(pattern, node, re.I):
                x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
                sh("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                return
        time.sleep(2)
    shot("failed")
    print(dump())
    sys.exit(f"FAIL: nothing to tap for {pattern}")

def level(n):
    sh("dumpsys", "battery", "set", "level", str(n))
    for _ in range(10):
        time.sleep(1)
        seen = dump()
        if "Battery Saver" in seen and "alertTitle" in seen:
            sh("input", "keyevent", "BACK")  # Android's own low battery pop-up, over the home screen
            continue
        if f"Battery {n} percent" in seen:
            print("ok: widget shows", n)
            return
    shot("failed")
    print(dump())
    sys.exit(f"FAIL: widget does not show {n}")

subprocess.run(["adb", "install", "-r", sys.argv[1]], check=True)
sh("dumpsys", "battery", "unplug")
sh("dumpsys", "battery", "set", "level", "76")
sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity")
time.sleep(3); shot("app-first-open")
tap('text="Add to home screen"')
time.sleep(4); shot("add-dialog")
tap(r'text="(Add to home screen|Add automatically|Add)"')
time.sleep(4)
tap('text="Keep it running"')
time.sleep(3)
tap('text="Allow"')
time.sleep(3); shot("app-set-up")
assert "On your home screen" in (d := dump()) and "Allowed to keep running" in d, d
sh("input", "keyevent", "HOME"); time.sleep(3)
for n in (76, 100, 31, 30, 16, 15, 9, 1, 0, 88):
    level(n); shot(f"home-{n:03}")
assert "isForeground=true" in sh("dumpsys", "activity", "services", PKG), "service not running"

# Android kills the app: it must come back by itself.
subprocess.run(["adb", "root"]); time.sleep(4)
pid = sh("pidof", PKG).strip()
sh("kill", "-9", pid)
for _ in range(60):
    time.sleep(2)
    if sh("pidof", PKG).strip() not in ("", pid): break
else:
    sys.exit("FAIL: did not restart after being killed")
level(64)
print("ok: came back after being killed")

tap('Battery 64 percent'); time.sleep(4); shot("after-tap")
top = [l for l in sh("dumpsys", "activity", "activities").splitlines() if "ResumedActivity" in l]
print(top)
assert any("settings" in l.lower() for l in top), "tap did not open battery settings"

# Phone restarts: the ring must start again without opening the app.
subprocess.run(["adb", "reboot"]); time.sleep(15)
subprocess.run(["adb", "wait-for-device"])
for _ in range(90):
    if sh("getprop", "sys.boot_completed").strip() == "1": break
    time.sleep(2)
time.sleep(45)
sh("input", "keyevent", "82"); sh("input", "keyevent", "HOME"); time.sleep(5)
sh("input", "swipe", "900", "1000", "150", "1000", "200"); time.sleep(3)  # the widget is on the second page
assert "isForeground=true" in sh("dumpsys", "activity", "services", PKG), "service did not start after restart"
sh("dumpsys", "battery", "unplug")
level(47); shot("after-restart")
print("ALL PASSED")
