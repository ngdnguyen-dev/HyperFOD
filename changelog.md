## HyperFOD v2.0.1 Universal (Tối ưu độ mượt WebUI 120Hz)
- **Fix triệt để đơ / lag WebUI trên Android WebView:**
  - Gỡ bỏ `backdrop-filter: blur(...)` trên toàn bộ card/modal gây nghẽn GPU khi cuộn và kéo thanh trượt.
  - Tối ưu Live Preview `<canvas>`: chỉ cấp phát kích thước 1 lần + đồng bộ vẽ qua `requestAnimationFrame` (không còn giật khi kéo slider).
  - Gộp khởi động WebUI thành **1 lệnh `init_bundle` siêu nhanh** (bỏ `dumpsys` và `check_update` ngầm lúc vừa mở trang).
  - Cache danh sách ứng dụng (`apps_launcher.cache`), thêm `loading="lazy" decoding="async"` cho icon thật, phân trang 45 mục + debounce tìm kiếm 110ms.
