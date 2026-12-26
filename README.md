# K39 Print 4.5 — mã nguồn

App Android in tem (ZY909, Bluetooth) và in giấy (Canon LBP252dw, Epson L805 qua Wi-Fi). Giấy phép GPL v3 trở lên,
xem `LICENSE` và `NOTICE`.

## Build (Windows, Git Bash)

Cần Android SDK (build-tools 35.0.0, platform android-35) và JDK 11 trở lên.

    bash build.sh

Ra `out/aligned.apk` (chưa ký). Muốn ký luôn:

    K39_KEYSTORE=/duong/dan/khoa-cua-ban.keystore bash build.sh

Điện thoại Android 9 trở lên.
