"""Test fixtures: barcode, GS1 QR and nutrition-label images for the emulator."""
import pathlib

import barcode
import qrcode
from barcode.writer import ImageWriter
from PIL import Image, ImageDraw, ImageFont

OUT = pathlib.Path(__file__).resolve().parent / "fixtures"
OUT.mkdir(exist_ok=True)


def ean(code: str, name: str) -> None:
    img = barcode.get("ean13", code[:12], writer=ImageWriter()).render(
        {"module_width": 0.6, "module_height": 30, "font_size": 14, "text_distance": 7, "quiet_zone": 6})
    canvas = Image.new("RGB", (1024, 1024), "white")
    img = img.convert("RGB")
    scale = 900 / img.width
    img = img.resize((900, int(img.height * scale)), Image.NEAREST)
    canvas.paste(img, (62, (1024 - img.height) // 2))
    canvas.save(OUT / name)


ean("8901058000290", "maggi.png")
ean("8901063162914", "mariegold.png")

qr = qrcode.make("https://id.gs1.org/01/08901719134845", box_size=20, border=4).convert("RGB")
qr.save(OUT / "parleg_gs1_qr.png")

W, H = 1200, 1500
label = Image.new("RGB", (W, H), "white")
d = ImageDraw.Draw(label)
font = lambda s, b=False: ImageFont.truetype(f"C:/Windows/Fonts/{'arialbd' if b else 'arial'}.ttf", s)
d.text((60, 50), "NUTRITION INFORMATION", font=font(54, True), fill="black")
d.text((60, 140), "Nutrient", font=font(40, True), fill="black")
d.text((680, 140), "Per 100 g", font=font(40, True), fill="black")
d.text((960, 140), "% RDA", font=font(40, True), fill="black")
rows = [("Energy (kcal)", "462", "7%"), ("Protein (g)", "7.4", "4%"), ("Carbohydrate (g)", "68.0", "8%"),
        ("Total Sugars (g)", "23.5", "-"), ("Added Sugars (g)", "22.0", "12%"), ("Total Fat (g)", "17.8", "8%"),
        ("Saturated Fat (g)", "8.6", "12%"), ("Trans Fat (g)", "0.1", "-"), ("Sodium (mg)", "310", "5%")]
for i, (name, value, rda) in enumerate(rows):
    y = 220 + i * 70
    d.line((60, y - 10, 1140, y - 10), fill="black", width=2)
    d.text((60, y), name, font=font(40), fill="black")
    d.text((680, y), value, font=font(40), fill="black")
    d.text((960, y), rda, font=font(40), fill="black")
text = ["INGREDIENTS: Refined wheat flour (Maida) (58%), Sugar,", "Refined palm oil, Whole wheat flour (Atta) (8%),",
        "Invert sugar syrup, Raising agents (503(ii), 500(ii)),", "Iodised salt, Milk solids, Emulsifiers (322, 472e),",
        "Flour treatment agent (223).", "ALLERGEN INFORMATION: Contains wheat, milk and soy."]
for i, line in enumerate(text):
    d.text((60, 920 + i * 62), line, font=font(38), fill="black")
label.save(OUT / "label.png")
print(sorted(p.name for p in OUT.iterdir()))
