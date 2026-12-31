"""Runs the real widget on an emulator's home screen and checks that it follows the battery."""
import io, re, subprocess, sys, time, os
PKG = "com.catstorm.batteryring"
os.makedirs("shots", exist_ok=True)

def sh(*a):
    return subprocess.run(["adb", "shell", *a], capture_output=True, text=True).stdout

ring_bounds = None

def last_drawn():
    return [l.split("BatteryRing: ")[1] for l in sh("logcat", "-d", "-s", "BatteryRing:I").splitlines() if "BatteryRing: " in l][-1]

def dump():
    global ring_bounds
    sh("rm", "-f", "/sdcard/u.xml")
    sh("uiautomator", "dump", "/sdcard/u.xml")
    seen = sh("cat", "/sdcard/u.xml")
    where = re.search(r'content-desc="Battery \d+ percent[^"]*"[^>]*bounds="([^"]+)"', seen)
    if where: ring_bounds = where.group(1)
    if "<node" not in seen and ring_bounds:
        # The pulsing bolt can keep uiautomator waiting. Use what the widget says it last drew.
        seen = f'<node content-desc="{last_drawn()}" bounds="{ring_bounds}" />'
    return seen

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
    print("stalls:", stalls())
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

def stalls():
    return [l for l in sh("logcat", "-d", "-b", "events,system").splitlines() if "am_anr" in l or "ANR in" in l or "Reason:" in l]

def settle():
    """The bare test phone must have a working home screen before Battery Ring goes anywhere near it."""
    time.sleep(30)
    for attempt in range(6):
        sh("input", "keyevent", "HOME"); time.sleep(5)
        seen = dump()
        if "responding" not in seen and "launcher" in seen:
            print("ok: home screen working before Battery Ring is installed, attempt", attempt + 1)
            return
        print("home screen stuck BEFORE Battery Ring is installed:", stalls()[-4:])
        sh("am", "force-stop", "com.google.android.apps.nexuslauncher")
        sh("am", "force-stop", "com.android.launcher3")
        time.sleep(20)
    sys.exit("FAIL: the bare test phone never got a working home screen")

settle()
# The update must install over the version already on the phone.
subprocess.run(["adb", "install", "previous.apk"], check=True)
subprocess.run(["adb", "install", "-r", sys.argv[1]], check=True)
print("ok: installs over the previous version")
sh("dumpsys", "battery", "unplug")
sh("dumpsys", "battery", "set", "level", "76")
sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity")
time.sleep(3); shot("app-first-open")
tap('text="Add to home screen"')
time.sleep(4); shot("add-dialog")
tap(r'text="(Add to home screen|Add automatically|Add)"')
time.sleep(4)
tap('text="Keep it running"')
time.sleep(3); shot("keep-1-question")
tap('text="Allow"')
time.sleep(3); shot("app-set-up")
d = dump()
assert "On your home screen" in d and "Allowed to keep running" in d, d
print("ok: one question, then ticked")
tap("Allowed to keep running"); time.sleep(2); shot("keep-2-all-done")
assert "All done" in dump(), "ticked button says nothing"
tap('text="Show the list"'); time.sleep(4); shot("keep-3-list")
assert any("settings" in l.lower() for l in sh("dumpsys", "activity", "activities").splitlines() if "topResumedActivity" in l), "list did not open"
print("ok: ticked button says all done and opens the list")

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

def bolt_shades():
    """How yellow the middle of the bolt is, over a few seconds."""
    from PIL import Image
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", ring_bounds))
    size = min(x2 - x1, y2 - y1)
    x, y = (x1 + x2) / 2, (y1 + y2) / 2 + size * (670 - 450) / 900
    out = []
    for i in range(14):
        raw = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout
        r, g, b = Image.open(io.BytesIO(raw)).convert("RGB").getpixel((int(x), int(y)))
        out.append(max(0, min(r, g) - b))
        time.sleep(.13)
    return out

def bolt(expect, name):
    time.sleep(2)
    shades = bolt_shades(); shot(name)
    print("bolt", name, shades)
    if expect and not (max(shades) > 150 and max(shades) - min(shades) > 60): sys.exit("FAIL: bolt is not pulsing")
    if not expect and max(shades) > 20: sys.exit("FAIL: bolt should not be showing")
    print("ok: bolt", "pulsing" if expect else "gone", name)

def ring_at():
    for node in re.findall(r"<node [^>]*>", dump()):
        if re.search(r'content-desc="Battery \d+ percent(, charging[^"]*)?"', node):
            x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
            return str((x1 + x2) // 2), str((y1 + y2) // 2)
    sys.exit("FAIL: percentage ring not on the home screen")

def tap_time(name, expect):
    """One tap shows the time, and about five seconds later the percentage is back."""
    x, y = ring_at()
    sh("input", "tap", x, y)
    time.sleep(.6); shot(name)
    seen = [last_drawn()]  # at once: reading the screen can take longer than the five seconds
    print("after tap:", seen)
    if not (seen and re.search(expect, seen[0])):
        sys.exit(f"FAIL: expected {expect}")
    time.sleep(6)
    ring_at()
    print("ok:", name, "and back to the percentage")

for n in (63, 62, 61): level(n)
tap_time("time-left", r"\d+ hours \d+ minutes left")

x, y = ring_at()
sh("input", "tap", x, y); time.sleep(1.5); sh("input", "tap", x, y); time.sleep(4); shot("after-second-tap")
top = [l for l in sh("dumpsys", "activity", "activities").splitlines() if "topResumedActivity" in l]
assert "settings" in top[0].lower(), f"second tap did not open battery settings: {top}"
print("ok: second tap opens the battery page")
sh("input", "keyevent", "HOME"); time.sleep(3)

sh("dumpsys", "battery", "set", "ac", "1"); sh("dumpsys", "battery", "set", "status", "2"); time.sleep(2)
bolt(True, "charging")
tap_time("just-plugged-in", r"no estimate yet|to full")
for n in (62, 63, 64, 65): level(n)
said = last_drawn(); print("widget says:", said)
if not re.search(r"65 percent, charging, \d+ hours \d+ minutes to full", said): sys.exit("FAIL: no time to full without a tap")
print("ok: time to full shows without a tap")
tap_time("time-to-full", r"\d+ hours \d+ minutes to full")
bolt(True, "charging-after-tap")
sh("dumpsys", "battery", "set", "status", "4"); bolt(False, "held-not-charging")
sh("dumpsys", "battery", "set", "status", "2"); bolt(True, "charging-again")
sh("am", "start", "-W", "-f", "0x10008000", "-n", f"{PKG}/.MainActivity"); time.sleep(3); shot("app-charging")
sh("input", "keyevent", "HOME"); time.sleep(3)
level(100); sh("dumpsys", "battery", "set", "status", "5"); time.sleep(2)
bolt(False, "bolt-gone-when-full")
tap_time("full", r", full")
level(70); sh("dumpsys", "battery", "set", "status", "2"); bolt(True, "charging-70")
sh("dumpsys", "battery", "unplug"); sh("dumpsys", "battery", "set", "status", "3"); bolt(False, "unplugged")

subprocess.run(["adb", "install", "samples.apk"], check=True)
sh("am", "start", "-W", "-n", f"{PKG}.samples/{PKG}.SamplesActivity"); 
for _ in range(60):
    time.sleep(2)
    clash = [l.split("RingCheck: ")[1] for l in sh("logcat", "-d", "-s", "RingCheck:I").splitlines() if "RingCheck: " in l]
    if "DONE" in clash: break
print("\n".join("ok: gaps " + l for l in clash))
if "DONE" not in clash or len(clash) != 6 or any(l.startswith("CLASH") for l in clash): sys.exit(f"FAIL: figures clash {clash}")
time.sleep(3); shot("samples")
sh("input", "keyevent", "HOME"); time.sleep(3)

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
tap_time("time-after-restart", r"left|no estimate yet")
# Last, because changing the screen size clears the test phone's home screen.
# The same width and larger text as a Samsung phone, then the largest text Android allows.
sh("wm", "density", "480")
for scale in ("1.0", "1.3", "2.0"):
    sh("settings", "put", "system", "font_scale", scale); time.sleep(3)
    sh("am", "force-stop", "com.android.settings"); sh("am", "force-stop", PKG)
    sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(3)
    shot(f"text-size-{scale}")
    assert "Allowed to keep running" in dump()
print("ALL PASSED")
