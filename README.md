# HyperFOD

**Module KernelSU / Magisk / APatch tuỳ biến lối tắt vân tay (FOD Quick Open) cho Xiaomi HyperOS — không cần LSPosed, cấu hình trực tiếp bằng WebUI & áp dụng ngay không cần khởi động lại.**

> Tác giả: **ngdnguyen** (`ngdnguyen-dev`)

---

## Tính năng chính

- **Không cần LSPosed / Xposed**: Patch nhẹ trực tiếp `MiuiSystemUI.apk` (chỉ 6 hook nhỏ + `classes5.dex`), giữ nguyên độ sạch khi ẩn root (`SUSFS`, `ReZygisk`, `TrickyStore`, `HMA-OSS`).
- **Hot Reload tức thì**: Mọi thay đổi trong WebUI lưu thẳng vào `Settings.Global` và áp dụng ngay ở lần giữ vân tay tiếp theo — không cần reboot hay restart SystemUI.
- **Tối đa 12 lối tắt linh hoạt**:
  - **15 chức năng tích hợp sẵn**: Quét mã QR Xiaomi, Bật/Tắt Đèn pin trực tiếp, Tìm kiếm, Máy ảnh, Quay video, Thêm sự kiện Lịch, Chụp màn hình, Chuyển Chuông/Rung/Im lặng, Phát/Tạm dừng nhạc, Bài tiếp theo, Máy tính, Ghi chú, Đồng hồ, Cài đặt, Wi-Fi.
  - **Chọn ứng dụng đã cài**: Bộ quét `hyperfod_tool.dex` đọc trực tiếp từ `PackageManager` hiển thị đầy đủ 100% tên gốc (Việt / Trung / Anh) + tuỳ chọn hiển thị cả app hệ thống/ẩn.
  - **Chế độ nâng cao**: Quét & mở thẳng **Activity cụ thể** (ví dụ màn hình quét QR ngân hàng/Zalo) hoặc **URI / Deep Link** (`https://`, `tel:`, `intent:...`).
  - Hỗ trợ vượt **Khoá ứng dụng (AppLock)** bằng chính vân tay đang mở.
- **4 kiểu bố cục (Layout)** & **4 chất liệu icon**:
  - Bố cục: **Cung tròn cổ điển**, **Vòng tròn đồng tâm**, **Tổ ong 2 tầng**, **Lưới nổi** (có **Live Preview** trực quan trong WebUI).
  - Chất liệu icon: **Kính mờ HyperOS (Frosted Glass)**, **Tròn**, **Bo góc (Squircle)**, **Icon gốc**, tuỳ chỉnh kích thước, bán kính, góc mở, độ mờ nền Blur và màu vòng chọn.
- **Tuỳ chỉnh thời gian ấn giữ**:
  - Chỉnh **độ trễ kích hoạt** (`50 – 1200 ms`, gốc HyperOS `500 ms` / `1000 ms` khi đang mở app).
  - Chỉnh **thời gian vòng tải bung menu** (`0 – 1000 ms`, gốc HyperOS `600 ms`).
- **Tự động kiểm tra & cài cập nhật**:
  - Hỗ trợ `updateJson` trực tiếp trong KernelSU Manager.
  - Có nút **Kiểm tra cập nhật** và **Tải & Cài đặt ngay** ngay trong WebUI.
- **Tự tối ưu hiệu năng**: Tự động biên dịch ART AOT (`speed`) cho `MiuiSystemUI` sau reboot để tốc độ mở khoá vân tay luôn mượt như gốc.

---

## Cài đặt

### Yêu cầu
- Máy Xiaomi / Redmi chạy **HyperOS** có vân tay dưới màn hình (bản Release dựng sẵn dành cho **Redmi Turbo 3 `peridot` – HyperOS 4.0 `OS4.0.3.0.XNPCNXM` / Android 17**).
- Đã root bằng **KernelSU / KernelSU-Next / APatch / Magisk** và đã cài **DisableApkVerification** (tắt kiểm tra chữ ký APK hệ thống).

### Cách cài
1. Tải file `HyperFOD_vX.Y.Z.zip` mới nhất tại mục **[Releases](https://github.com/ngdnguyen-dev/HyperFOD/releases)**.
2. Flash qua KernelSU Manager (hoặc Magisk / APatch) rồi **khởi động lại máy 1 lần**.
3. Mở **KernelSU Manager → Mô-đun → HyperFOD → WebUI** để thêm app, đổi bố cục, chỉnh thời gian giữ và bấm **Lưu & Áp dụng ngay**.
4. Từ **màn hình khoá / AOD**, chạm giữ vân tay mở khoá thêm một chút (~0.3–0.6s tuỳ chỉnh) để bung vòng lối tắt và trượt ngón tay để mở.

---

## Tự build cho máy / bản ROM HyperOS khác

```bash
python scripts/build_module.py --apk path/to/MiuiSystemUI.apk --out dist/HyperFOD_v1.2.0.zip
```

Yêu cầu trên máy tính: JDK 11+, Android SDK (`android.jar`, `d8`, `zipalign`), `smali` & `baksmali`.
