# Tối ưu Xiaomi

**[Tiếng Việt](#tiếng-việt)** · **[English](#english)** · **[Ủng hộ / Donate](#ủng-hộ--donate)** · [Tải APK / Download](https://github.com/tdivam77/toiuuxiaomi/raw/main/ToiUuXiaomi.apk)

## Tiếng Việt

App nhỏ cho máy Xiaomi chạy ROM Trung Quốc (HyperOS), không cần root. Mới thử trên Xiaomi 15 Ultra, Android 17; máy khác có thể có chỗ chưa chạy.

### Tính năng

- **Google Lens**: giữ phím nguồn ở mọi nơi; giữ thanh điều hướng ở màn hình chính; trong app khác thì chạm vào thanh, khi thanh sáng lên chạm lần nữa (HyperOS giữ riêng thao tác nhấn giữ trong app).
- **Thông báo đẩy (FCM)**: giữ để HyperOS không chặn, tự giãn nhịp vào những giờ bạn thường không dùng máy để đỡ tốn pin.
- **Quyền thông báo**: tự cấp cho app tải về, trừ app bạn đã tự tắt.
- **Ngôn ngữ hệ thống**: ghép gói ngôn ngữ vào chủ đề đang dùng; đổi chủ đề khác thì app tự ghép lại (cần Wi-Fi, không áp dụng cho chủ đề trả phí). Gói ngôn ngữ phải tự làm, xem [Make a language pack](#make-a-language-pack).
- **Màn hình chính**: gom app nằm rời vào thư mục thật của HyperOS theo từng loại; có app mới thì hỏi bạn có muốn sắp xếp không.
- **App rác**: gỡ hoặc tắt app cài sẵn, khôi phục lại được.
- **Font chữ**: Google Sans, Inter, Nunito, Montserrat hoặc file .ttf của bạn.
- **Cập nhật**: mỗi ngày so phiên bản với GitHub một lần và báo khi có bản mới.

### Cài đặt

1. Trên điện thoại, bật Tùy chọn nhà phát triển, **Gỡ lỗi USB** và **Gỡ lỗi USB (Cài đặt bảo mật)**.
2. Trên máy tính Windows, tải kho này về và cài [platform-tools](https://developer.android.com/tools/releases/platform-tools) của Google.
3. Cắm cáp, mở khóa điện thoại rồi chạy:

   ```
   powershell -ExecutionPolicy Bypass -File setup.ps1 -Adb duong\dan\adb.exe
   ```

   Điện thoại hỏi hai lần: cho cài app, và luôn cho phép khóa của app. Thêm `-Pack goi.mtz` nếu có gói ngôn ngữ.
4. Xong thì có thể tắt Tùy chọn nhà phát triển. Cử chỉ và thông báo vẫn chạy. Các mục khác cần Wi-Fi: app tự bật gỡ lỗi không dây trong lúc làm rồi tắt đi.

### Giới hạn

- HyperOS có thể gỡ gói ngôn ngữ một lúc sau khi khởi động lại máy. App sẽ hiện thông báo, bấm một lần để áp dụng lại.
- Một số app cài sẵn không gỡ được, app chỉ tắt chúng đi.

## English

A small app for Xiaomi phones on the China ROM (HyperOS). No root. Tested only on a Xiaomi 15 Ultra with Android 17; parts of it may not work on other phones.

### Features

- **Google Lens**: hold the power button anywhere; hold the navigation line on the home screen; inside other apps tap the line and tap again when it lights up (HyperOS keeps the hold for itself there).
- **Push notifications (FCM)**: keeps HyperOS from blocking them, and checks less often in the hours you usually leave the phone alone, to save battery.
- **Notification permission**: granted to downloaded apps, except those you turned off yourself.
- **System language**: merges a language pack into the theme in use, and does it again by itself after you change the theme (needs Wi-Fi; not for paid themes). You make the pack yourself, see below.
- **Home screen**: sorts loose apps into real HyperOS folders by kind, and offers to do so when you install a new app.
- **Junk apps**: removes or turns off preinstalled apps, and can bring them back.
- **Fonts**: Google Sans, Inter, Nunito, Montserrat or your own .ttf file.
- **Updates**: compares its version with GitHub once a day and tells you about a newer one.

The app itself speaks 18 languages.

### Install

1. On the phone, turn on Developer options, **USB debugging** and **USB debugging (Security settings)**.
2. On a Windows PC, download this repository and Google's [platform-tools](https://developer.android.com/tools/releases/platform-tools).
3. Connect the cable, unlock the phone and run:

   ```
   powershell -ExecutionPolicy Bypass -File setup.ps1 -Adb path\to\adb.exe
   ```

   The phone asks twice: to install the app, and to always allow its key. Add `-Pack language.mtz` if you have a language pack.
4. You may then turn Developer options off. Gestures and notifications keep working. The other features need Wi-Fi: the app turns wireless debugging on while it works and off again afterwards.

### Limits

- HyperOS may take the language pack away some time after a restart. The app then shows a notification; one tap applies it again.
- Some preinstalled apps cannot be removed, only turned off.

### Make a language pack

1. Pull the phone's system apps into a folder, one `<package>.apk` each.
2. Translate into `i18n/translations/<lang>/own-*.json` as `{"English": "translation"}`. `aosp.py` fills in Android's own texts (Apache 2.0).
3. `python -I i18n/build.py aapt2 <phone apks> - i18n/translations <lang> pack.mtz`

`-` can be a folder with APKs from an official international ROM that you downloaded yourself (`rom.py`, `erofs.py`). Such a pack holds the manufacturer's text, so it is for your own phone only. Do not publish it.

### Build

`build.ps1` needs a JDK, `android.jar` and build-tools in `toolchain/`. Your signing key is created on first use; never commit it.

## Ủng hộ / Donate

App miễn phí. Nếu thấy có ích, bạn có thể ủng hộ tùy tâm. / The app is free. If it helps you, a donation is welcome.

| VietinBank (VietQR) | PayPal | Binance Pay |
|---|---|---|
| **0397749770**<br>Nguyen Manh Toan | **tdivam77@gmail.com** | **tdivam77@gmail.com** |

<img src="app/res/drawable-nodpi/qr_donate.png" width="280" alt="VietQR: VietinBank 0397749770, Nguyen Manh Toan">

Hỗ trợ / Support: Zalo [0397749770](https://zalo.me/0397749770)

---

Không liên quan đến Xiaomi hay Google. / Not affiliated with Xiaomi or Google. Third-party notices: [THIRD_PARTY.md](THIRD_PARTY.md).
