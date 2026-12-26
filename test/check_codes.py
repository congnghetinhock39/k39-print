"""Read back the pictures made by CodesTest.java (OpenCV)."""
import sys, cv2

d = sys.argv[1]
want = ["K39", "https://congnghetinhock39.vn", "Công nghệ Tin học K39 - 0912 73 53 03", "x" * 150, "y" * 400]
ok = True
for i, w in enumerate(want):
    got = cv2.QRCodeDetector().detectAndDecode(cv2.imread(f"{d}/qr{i}.pgm"))[0]
    print("QR", i, "OK" if got == w else f"SAI: {got!r}")
    ok &= got == w
for i, w in enumerate(["K39-RQ123", "0912735303"]):
    try:
        got = cv2.barcode.BarcodeDetector().detectAndDecode(cv2.imread(f"{d}/bar{i}.pgm"))[0]
    except Exception as e:
        got = f"(OpenCV không đọc được: {e})"
    print("CODE128", i, got)
sys.exit(0 if ok else 1)
