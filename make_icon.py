"""App icon: the K39 Print logo anh Thang supplied (logo-app.png), on black, inside the launcher's mask."""
from PIL import Image

SIZE, ART = 432, 264  # adaptive icon canvas; the art, small enough that rounded masks keep its frame
logo = Image.open("logo-app.png").convert("RGBA").resize((ART, ART), Image.LANCZOS)
img = Image.new("RGBA", (SIZE, SIZE), "black")
img.alpha_composite(logo, ((SIZE - ART) // 2, (SIZE - ART) // 2))
img.save("res/mipmap-xxxhdpi/ic_front.png")
