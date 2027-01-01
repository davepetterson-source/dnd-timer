"""Prints one small contact sheet of the screenshots into the log, as base64."""
import base64, glob, io
from PIL import Image
files = sorted(glob.glob("shots/*.png"))
print("SHOTS", files)
sheet = Image.new("RGB", (330 * 6, 740 * ((len(files) + 5) // 6)))
for i, f in enumerate(files):
    sheet.paste(Image.open(f).convert("RGB").resize((324, 720)), (330 * (i % 6), 740 * (i // 6)))
out = io.BytesIO()
sheet.save(out, "JPEG", quality=80)
data = base64.b64encode(out.getvalue()).decode()
for i in range(0, len(data), 2000):
    print("B64:" + data[i:i + 2000])
for f in files:
    if any(k in f for k in ("h4-", "9-dial", "99-icon", "h90-", "2-on", "6-zero-1", "3-metal", "7-720")):
        out = io.BytesIO(); Image.open(f).convert("RGB").save(out, "JPEG", quality=88)
        data = base64.b64encode(out.getvalue()).decode()
        for i in range(0, len(data), 2000): print("FULL:" + f[6:-4] + ":" + data[i:i + 2000])
