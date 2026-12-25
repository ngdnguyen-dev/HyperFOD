# HyperFOD (Universal)

**Module KernelSU / Magisk / APatch tuỳ biến lối tắt vân tay (FOD Quick Open) cho Xiaomi HyperOS — không cần LSPosed, gói cài đặt Universal siêu nhẹ (~1.3 MB) tự patch trực tiếp trên điện thoại, cấu hình bằng WebUI với Icon thật & áp dụng ngay không cần reboot.**

> Tác giả: **ngdnguyen** (`ngdnguyen-dev`)

---

## Tính năng nổi bật (v2.0.0 Universal)

- **Universal On-Device Patcher (~1.3 MB thay vì 64 MB):**
  - Tự động trích `MiuiSystemUI.apk` gốc ngay trên máy người dùng khi flash, patch bytecode bằng `dexlib2` và tự `zipalign` 4-byte chuẩn bằng pure Java.
  - Không còn phụ thuộc 1 bản ROM cố định, tương thích nhiều máy Xiaomi / Redmi / POCO chạy HyperOS và tự huỷ an toàn nếu không tìm thấy hook (chống bootloop).
- **Không cần LSPosed / Xposed:** giữ nguyên độ sạch cho bộ ẩn root (`SUSFS`, `ReZygisk`, `TrickyStore`, `HMA-OSS`).
- **Tối ưu hiệu năng & Cảm giác mượt mà:**
  - **Background Icon Pre-warm & Cache** (nạp sẵn icon trên luồng nền, không khựng khi bung 10–12 app).
  - **Chỉnh thời gian ấn giữ:** độ trễ kích hoạt (`50–1200 ms`), thời gian vòng tải (`0–1000 ms`), giữ nhanh cả khi đang mở app.
  - **Hiệu ứng lò xo (`OvershootInterpolator`) & tốc độ bung (`50–350 ms`)**.
  - **Độ nhạy Trượt nhanh (`Fast-Slide`):** vuốt thẳng khỏi vùng vân tay để bung menu tức thì.
  - **Tuỳ chỉnh rung Haptic:** Tắt / Nhẹ / Vừa / Mạnh.
  - Tự động biên dịch ART AOT (`speed`) cho `MiuiSystemUI` sau reboot.
- **WebUI hiện đại & Đầy đủ tiện ích:**
  - **Icon thật 100% của ứng dụng** ngay trong danh sách chọn app và trên khung **Xem trước trực tiếp (Live Preview)**.
  - **100% tên gốc Việt / Trung / Anh** cho mọi ứng dụng + tuỳ chọn hiện app hệ thống/ẩn.
  - **App Shortcuts:** đọc và mở trực tiếp lối tắt ẩn của app (Quét QR, Chuyển tiền, Ghi chú mới...) qua `LauncherApps`.
  - **Lệnh Shell Root (`type: "shell"`):** chạy script/lệnh root trực tiếp khi vuốt vân tay qua daemon `inotifyd` 0% CPU.
  - **20 chức năng tích hợp sẵn:** Quét QR Xiaomi, Đèn pin, Tìm kiếm, Máy ảnh, Quay video, Lịch, Chụp màn hình, Chế độ chuông, Không làm phiền (DND), Tự xoay, Sáng tối đa, Khoá màn hình, Media (Play/Pause/Next/Prev), Máy tính, Ghi chú, Đồng hồ, Cài đặt, Wi-Fi.
  - **Quản lý nhiều Bộ cấu hình (Profiles):** chuyển đổi nhanh bộ lối tắt chỉ 1 chạm.
  - **Tự kiểm tra & cài cập nhật:** hỗ trợ `updateJson` của KernelSU Manager và nút cập nhật 1 chạm ngay trong WebUI.

---

## Cài đặt

1. Tải file `HyperFOD_v2.0.0_Universal.zip` (~1.3 MB) tại mục **[Releases](https://github.com/ngdnguyen-dev/HyperFOD/releases)**.
2. Đảm bảo máy đã bật **DisableApkVerification** (tắt kiểm tra chữ ký APK hệ thống).
3. Flash qua **KernelSU / KernelSU-Next / APatch / Magisk** (quá trình tự patch mất khoảng 10–20 giây), sau đó **khởi động lại máy 1 lần**.
4. Mở **WebUI** của module **HyperFOD** để tuỳ biến lối tắt, bố cục, tốc độ giữ & lưu áp dụng ngay không cần reboot!

---

## Tự build từ mã nguồn

```bash
python scripts/build_module.py --out dist/HyperFOD_v2.0.0_Universal.zip
```
