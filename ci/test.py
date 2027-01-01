"""Runs the real app on an emulator, feeds its sensors known angles and checks what the app reads."""
import math, os, re, subprocess, sys, time
PKG = "com.catstorm.staralign"
os.makedirs("shots", exist_ok=True)
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True).stdout
def sh(*a): return adb("shell", *a)
def shot(n):
    with open(f"shots/{n}.png", "wb") as f: f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def start(): sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(5)
def restart(): sh("am", "force-stop", PKG); start()
def read():
    sh("logcat", "-c"); 
    for _ in range(20):
        time.sleep(1.5)
        l = [x for x in sh("logcat", "-d", "-s", "StarAlign:I").splitlines() if "heading=" in x]
        if l: return dict(re.findall(r"(\w+)=(\S+)", l[-1]))
    print(sh("logcat", "-d", "-b", "crash")[-4000:]); shot("zz-failed"); sys.exit("FAIL: app says nothing")
def tap(w): x, y = read()[w].split(","); sh("input", "tap", x, y); time.sleep(1)
def need(ok, what, r=""):
    print("ok:" if ok else "FAIL:", what, r, flush=True)
    if not ok: shot("zz-failed"); sys.exit(1)
def off(a, b): return abs((a - b + 180) % 360 - 180)
def pose(mag_heading, alt, side=0, strength=1, dx=0, dy=0):
    """Phone pointing at a magnetic heading, top raised by alt, right edge raised by side. dx, dy: the sensor's own error."""
    H, A = math.radians(mag_heading), math.radians(alt)
    y = (math.sin(H)*math.cos(A), math.cos(H)*math.cos(A), math.sin(A)); x0 = (math.cos(H), -math.sin(H), 0)
    z0 = (x0[1]*y[2]-x0[2]*y[1], x0[2]*y[0]-x0[0]*y[2], x0[0]*y[1]-x0[1]*y[0])
    Q = math.asin(max(-1, min(1, math.sin(math.radians(side))/max(1e-9, z0[2]))))
    x = [x0[i]*math.cos(Q)+z0[i]*math.sin(Q) for i in range(3)]; z = [z0[i]*math.cos(Q)-x0[i]*math.sin(Q) for i in range(3)]
    B = (0, 17.8*strength, -46.2*strength)
    m = [sum(B[i]*v[i] for i in range(3)) for v in (x, y, z)]
    up = [x[2], y[2], z[2]]
    up[0] += math.radians(dx); up[1] += math.radians(dy); g = math.sqrt(sum(u*u for u in up)); up = [9.81*u/g for u in up]
    adb("emu", "sensor", "set", "acceleration", ":".join(f"{v:.5f}" for v in up))
    adb("emu", "sensor", "set", "magnetic-field", ":".join(f"{v:.4f}" for v in m))

print(adb("emu", "sensor", "status"))
sh("settings", "put", "global", "hide_error_dialogs", "1")
time.sleep(40)
sh("am", "force-stop", "com.google.android.apps.nexuslauncher"); time.sleep(8)
need("Success" in subprocess.run(["adb", "install", sys.argv[1]], capture_output=True, text=True).stdout, "installs")
pose(20, 54); sh("am", "start", "-W", "-n", f"{PKG}/.MainActivity"); time.sleep(6); shot("00-first-open-asks")
sh("am", "force-stop", "com.google.android.permissioncontroller"); time.sleep(2)
restart(); r = read(); need(r["true"] == "false", "says magnetic until it knows where it is", r); shot("01-no-position")
sh("pm", "grant", PKG, "android.permission.ACCESS_FINE_LOCATION"); sh("pm", "grant", PKG, "android.permission.ACCESS_COARSE_LOCATION")
sh("settings", "put", "secure", "location_mode", "3")
restart()
for _ in range(25):
    adb("emu", "geo", "fix", "-1.08", "53.96", "20"); r = read()
    if r["true"] == "true" and float(r["declination"]) < 5: break
need(r["true"] == "true", "finds its position", r)
dec = float(r["declination"]); need(-1 < dec < 3, "sensible difference between true and magnetic", dec)

for h, alt, side in ((0, 54, 0), (359, 53.9, 0), (4, 51, 1.5), (90, 0, 0), (184, 42.5, -2), (270, 20, 0), (300, 80, 0)):
    pose(h, alt, side); time.sleep(1); restart(); time.sleep(4); r = read()
    need(off(float(r["heading"]), h + dec) < 1.5, f"true heading for {h} magnetic", r["heading"])
    need(abs(float(r["altitude"]) - alt) < .15, f"altitude {alt}", r["altitude"])
    need(abs(float(r["side"]) - side) < .15, f"side {side}", r["side"])
    need(r["metal"] == "false", "no false metal warning", r["field"]); shot(f"1-h{h}-a{alt}")
pose(-dec, 53.96); restart(); time.sleep(4); r = read(); shot("2-on-target")
need(off(float(r["heading"]), 0) < 1, "on true north", r["heading"])

pose(3, 51); time.sleep(1); restart(); time.sleep(4); r = read()
need(r["magnetic"] == "false" and off(float(r["shown"]), 3 + dec) < .7, "opens on true north", r["shown"]); t = float(r["shown"])
tap("head"); time.sleep(1); r = read(); shot("8-magnetic")
need(r["magnetic"] == "true" and abs(off(t, float(r["shown"])) - dec) < .3, "tap shows magnetic", r["shown"])
tap("lock"); tap("head"); r = read(); need(r["magnetic"] == "false" and off(float(r["shown"]), t) < .3, "switches while locked", r["shown"])
tap("lock"); tap("head"); need(read()["magnetic"] == "true", "magnetic again")
restart(); need(read()["magnetic"] == "false", "back to true north when reopened")
pose(0, 54); time.sleep(1); restart(); time.sleep(4); tap("head"); time.sleep(1); r = read(); shot("8-magnetic-on")
need(r["magnetic"] == "true" and off(float(r["shown"]), 0) < 1, "on magnetic north", r["shown"])
restart(); pose(0, 54, 0, 1.35); time.sleep(3); r = read(); need(r["metal"] == "true", "warns about metal", r["field"]); shot("3-metal"); pose(0, 54)
time.sleep(3); tap("lock"); pose(0, 30); time.sleep(4); r = read()
need(r["locked"] == "true" and abs(float(r["altitude"]) - 54) < .2, "lock holds the reading", r["altitude"]); shot("4-locked")
tap("lock"); time.sleep(3); r = read(); need(abs(float(r["altitude"]) - 30) < .2, "unlock lets go", r["altitude"])

tap("cal"); time.sleep(1); shot("5-calibrate"); need(read()["step"] == "4", "calibrate opens"); tap("a"); need(read()["step"] == "0", "calibrate closes")
# Zero: refused on a slope, refused if not turned round, then done properly on a table that isn't level.
tap("zerobtn"); shot("6-zero-1"); tap("a"); time.sleep(4); need(read()["step"] == "5", "refuses to zero on a slope"); shot("6-zero-refused"); tap("a")
pose(10, .8, 1.5, 1, .6, -1.0); time.sleep(3); restart()
tap("zerobtn"); tap("a"); time.sleep(4); need(read()["step"] == "2", "first reading taken"); shot("6-zero-2")
tap("a"); time.sleep(4); need(read()["step"] == "5" and read()["zero"] == "0.00,0.00", "refuses when not turned round"); tap("a")
tap("zerobtn"); tap("a"); time.sleep(4); need(read()["step"] == "2", "first reading taken")
pose(190, -.8, -1.5, 1, .6, -1.0)
for _ in range(30):
    time.sleep(3); r = read()
    if off(float(r["heading"]), 190) < 30: break
tap("a"); time.sleep(4); shot("6-zero-done"); r = read(); zx, zy = map(float, r["zero"].split(","))
need(abs(zx - .6) < .1 and abs(zy + 1) < .1, "finds the phone's own error, not the table's", r["zero"]); tap("a")
r = read(); need(abs(float(r["altitude"]) + .8) < .15 and abs(float(r["side"]) + 1.5) < .15, "true slope of the table after zeroing", r)
restart(); need(read()["zero"] == r["zero"], "zero remembered")
tap("zerobtn"); tap("b"); need(read()["zero"] == "0.00,0.00", "zero can be cleared")

pose(3, 2.4, 1); time.sleep(3); restart(); shot("2-on-nearly-flat")
for a in (-12, 48, 90): pose(3, a); time.sleep(3); restart(); shot(f"9-dial{a}"); need(abs(float(read()["altitude"]) - a) < .2, f"digits at {a}")
pose(3, 52.5, .6)
for size, dens in (("1080x2340", 450), ("1080x2109", 450), ("720x1280", 320), ("1440x3200", 560)):
    sh("wm", "size", size); sh("wm", "density", str(dens)); sh("settings", "put", "system", "font_scale", "1.3"); time.sleep(3); restart(); shot(f"7-{size}"); read()
sh("wm", "size", "reset"); sh("wm", "density", "reset"); sh("am", "start", "-W", "-a", "android.settings.APPLICATION_DETAILS_SETTINGS", "-d", f"package:{PKG}"); time.sleep(8); shot("99-icon")
need(not sh("logcat", "-d", "-b", "crash").count(PKG), "no crashes")
print("ALL PASSED")
