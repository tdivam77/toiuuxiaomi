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
- **Font chữ**: Google Sans, Inter, Nunito, Montserrat hoặc file .ttf của bạn (file đã chọn sẽ có sẵn trong danh sách ở lần sau).
- **Cập nhật**: mỗi ngày so phiên bản với GitHub một lần và báo khi có bản mới.

### Cài đặt

Không cần máy tính, chỉ cần Wi-Fi:

1. Tải [ToiUuXiaomi.apk](https://github.com/tdivam77/toiuuxiaomi/raw/main/ToiUuXiaomi.apk) về điện thoại, cài và mở app.
2. Cho phép app chạy ngầm, rồi bấm **Tiếp tục** ở thẻ trên cùng. App chỉ từng bước: bật Tùy chọn nhà phát triển, rồi đồng ý chia sẻ màn hình để app tự đọc mã ghép nối. Hình chỉ nằm trong bộ nhớ lúc đọc, không lưu, không gửi đi đâu, và app tự ngừng khi ghép xong. Không muốn chia sẻ thì tự nhập mã.
3. Trong Tùy chọn nhà phát triển, bật **USB debugging (Security settings)** và **Wireless debugging**, chạm vào **Wireless debugging** > **Pair device with pairing code**. App tự làm phần còn lại.
4. Xong thì bấm **Tắt Tùy chọn nhà phát triển** ở trên cùng nếu muốn. Cử chỉ và thông báo vẫn chạy. Các mục khác cần Wi-Fi: app tự bật gỡ lỗi không dây trong lúc làm rồi tắt đi.

Cách khác, bằng máy tính Windows và cáp: bật cả **Gỡ lỗi USB**, tải kho này và [platform-tools](https://developer.android.com/tools/releases/platform-tools), rồi chạy `powershell -ExecutionPolicy Bypass -File setup.ps1 -Adb duong\dan\adb.exe`. Thêm `-Pack goi.mtz` nếu có gói ngôn ngữ.

### Giới hạn

- **Chỉ khi bạn dùng gói ngôn ngữ:** HyperOS tự gỡ các gói không lấy từ kho giao diện của Xiaomi, khoảng 30 phút sau khi khởi động máy rồi mỗi 8 giờ. App tự áp dụng lại, thường trong chưa đầy một phút, bạn không phải bấm gì (đo trên Xiaomi 15 Ultra: 40 giây khi màn hình sáng và không có Wi-Fi). Đang gọi hoặc xoay ngang màn hình thì app chờ xong mới làm.
- Để tự áp dụng lại, app cần Wi-Fi, hoặc **USB debugging** đang bật. Tắt USB debugging thì chỉ còn cách qua Wi-Fi. Sau mỗi lần khởi động lại, máy cần bắt được Wi-Fi một lần. Không có cả hai thì app chờ và hiện thông báo.
- Android quên khóa ghép nối nếu 7 ngày liền không dùng đến, ví dụ khi không có Wi-Fi. Khi đó phải ghép nối lại.
- Cử chỉ và thông báo không bị việc gỡ gói ảnh hưởng.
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
- **Fonts**: Google Sans, Inter, Nunito, Montserrat or your own .ttf file (a file you have chosen stays in the list).
- **Updates**: compares its version with GitHub once a day and tells you about a newer one.

The app itself speaks 18 languages.

### Install

No computer needed, only Wi-Fi:

1. Download [ToiUuXiaomi.apk](https://github.com/tdivam77/toiuuxiaomi/raw/main/ToiUuXiaomi.apk) on the phone, install and open it.
2. Let the app run in the background, then tap **Continue** in the card at the top. The app shows one step at a time: turn on Developer options, then allow screen sharing, so that it can read the pairing code itself. Pictures stay in memory while they are read, nothing is saved or sent, and it stops once paired. You can also enter the code yourself.
3. In Developer options turn on **USB debugging (Security settings)** and **Wireless debugging**, tap **Wireless debugging** > **Pair device with pairing code**. The app does the rest.
4. You may then tap **Turn Developer options off** at the top. Gestures and notifications keep working. The other features need Wi-Fi: the app turns wireless debugging on while it works and off again afterwards.

Or with a Windows PC and a cable: turn on **USB debugging** too, download this repository and [platform-tools](https://developer.android.com/tools/releases/platform-tools), and run `powershell -ExecutionPolicy Bypass -File setup.ps1 -Adb path\to\adb.exe`. Add `-Pack language.mtz` if you have a language pack.

### Limits

- **Only if you use a language pack:** HyperOS removes packs that do not come from Xiaomi's theme store, about 30 minutes after a start and then every 8 hours. The app applies the pack again by itself, usually in less than a minute, with nothing to tap (measured on a Xiaomi 15 Ultra: 40 seconds with the screen on and no Wi-Fi). During a call or in landscape it waits until that is over.
- For this the app needs Wi-Fi, or **USB debugging** left on. With USB debugging off only the way over Wi-Fi is left. After every restart the phone needs Wi-Fi once. With neither, the app waits and shows a notification.
- Android forgets the pairing key when it is not used for 7 days in a row, for example without Wi-Fi. Then the phone has to be paired again.
- Gestures and notifications are not affected by the removal.
- Some preinstalled apps cannot be removed, only turned off.

### Make a language pack

1. Pull the phone's system apps into a folder, one `<package>.apk` each.
2. Translate into `i18n/translations/<lang>/own-*.json` as `{"English": "translation"}`. `aosp.py` fills in Android's own texts (Apache 2.0).
3. `python -I i18n/build.py aapt2 <phone apks> - i18n/translations <lang> pack.mtz`

`-` can be a folder with APKs from an official international ROM that you downloaded yourself (`rom.py`, `erofs.py`). Such a pack holds the manufacturer's text, so it is for your own phone only. Do not publish it.

### Build

`build.ps1` needs a JDK, `android.jar` and build-tools in `toolchain/`. Your signing key is created on first use; never commit it. `build.ps1 -Own` puts your own `out/vi.mtz` and `out/fonts/*.ttf` inside a private APK, `out/ToiUuXiaomi-own.apk`; do not pass it on.

## Ủng hộ / Donate

App miễn phí. Nếu thấy có ích, bạn có thể ủng hộ tùy tâm. / The app is free. If it helps you, a donation is welcome.

| VietinBank (VietQR) | PayPal | Binance Pay |
|---|---|---|
| **0397749770**<br>Nguyen Manh Toan | **tdivam77@gmail.com** | **tdivam77@gmail.com** |

<img src="app/res/drawable-nodpi/qr_donate.png" width="280" alt="VietQR: VietinBank 0397749770, Nguyen Manh Toan">

Hỗ trợ / Support: Zalo [0397749770](https://zalo.me/0397749770)

---

Không liên quan đến Xiaomi hay Google. / Not affiliated with Xiaomi or Google. Third-party notices: [THIRD_PARTY.md](THIRD_PARTY.md).
