# Lộ trình đại tu ColorOS17 Dialer

## Bản 6.0 (giữ phong cách kính lỏng ColorOS 17)
- Thanh điều hướng 4 tab: Gần đây · Danh bạ · Khiên · Cài đặt.
- Gần đây: hàng liên hệ yêu thích (chạm để gọi, nhấn giữ xem chi tiết).
- Danh bạ: chạm mở màn chi tiết liên hệ (gọi theo SIM, SMS, Zalo, ghi chú, lịch sử, sửa, chặn); nhấn giữ mở menu nhanh.
- Khiên: vòng tiến độ quyền, mục Vừa chặn (bỏ chặn một chạm); công tắc chuyển sang tab Cài đặt.
- Đang gọi: ảnh hoặc chữ cái người gọi, khay điều khiển kiểu tấm kính.
- Số phiên bản 6.0.x.

### Ghi âm cuộc gọi
- Ô "Ghi âm" trong cuộc gọi, tự ghi theo ba mức (tắt, số ngoài danh bạ, mọi cuộc), danh sách bản ghi có nghe lại, tua, đổi tốc độ, chia sẻ, lưu ra máy, xóa.
- Hai cách thu: **bằng mic** (quyền micro và dịch vụ trợ năng của app; tiếng người bên kia chỉ rõ khi mở loa ngoài) và **hai chiều** (cần ứng dụng Shizuku, thu thẳng tiếng cuộc gọi). App tự chọn cách tốt nhất đang dùng được.
- Tệp AAC/M4A nằm trong bộ nhớ riêng của app, không đưa lên sao lưu đám mây. Mã nguồn ở `core/record/`.

### Sửa sau ba lượt rà soát
- Cuộc gọi: hai cuộc gọi cùng lúc không còn lẫn trạng thái và thời lượng; cuộc gọi nhóm có danh sách thành viên; hỏi SIM khi hệ thống chưa biết gọi bằng SIM nào; các ô Loa, Mic, Giữ máy đọc trạng thái thật; chọn đường tiếng khi có Bluetooth; báo lý do kết thúc; ô "Gọi thêm".
- Màn hình chỉ tắt khi áp tai lúc nghe bằng loa trong. Từ chối kèm tin nhắn không còn gửi hai tin.
- Có thông báo Nghe / Từ chối khi hệ thống không mở được màn hình gọi; không còn hai thông báo nhỡ; mở mục Gần đây thì đánh dấu đã xem.
- Lọc số: không còn tính nhầm cuộc gọi đi; lỗi lọc thì cho cuộc gọi đi qua; "Bỏ chặn" và "Hoàn tác" gỡ hẳn khỏi danh sách chặn của máy.
- Bàn phím: mã dài tới 48 ký tự, `#số#` mở app gốc và chỉ cần bấm thêm phím #, giữ `*` / `#` để thêm nghỉ / chờ, giữ `1` gọi hộp thư thoại, không còn thông báo "đã dán" mỗi lần mở.
- Danh bạ không còn giới hạn 500 người, xếp theo bảng chữ cái tiếng Việt; đổi số liên hệ và chuẩn hóa 11 về 10 số đã chạy đúng.
- Tự gọi lại dừng khi có người nhấc máy và chạy đủ số lần.

## Đã làm (đã qua kiểm tra kiểu Kotlin và chạy 37 test đơn vị ngoài máy thật)
- Sửa lỗi kiểm tra cập nhật (so sánh phiên bản theo từng thành phần), nhãn phiên bản lấy từ `versionName`.
- Tab Khiên AI: ô tìm kiếm cài đặt (không phân biệt dấu), thẻ Quyền hệ thống lên đầu khi còn thiếu quyền và tự làm mới khi quay lại app.
- Cài đặt giao diện: công tắc **Tương phản cao** và **Giảm chuyển động**.
- Bàn phím: nhãn **ĐÃ XÁC MINH / NGHI NGỜ / CẢNH BÁO** khi gõ số; máy 2 SIM có hai nút **Gọi SIM 1 / SIM 2**.
- Nhật ký: tích xanh chỉ cho đơn vị đã xác minh, chữ cái đầu cho người trong danh bạ, mũi tên hướng gọi, dòng gọn hơn.
- Màn hình gọi: nhãn nút Loa / Mic / Giữ máy đổi theo trạng thái.
- Nhật ký chia nhóm theo ngày (Hôm nay, Hôm qua, Thứ…), viền thẻ nhẹ hơn.
- Danh bạ chia nhóm Yêu thích rồi A–Z (có Đ).
- Cuộc gọi: vuốt quay lại không còn mất chỉ báo. Có thông báo "Đang gọi" (chạm để quay lại, nút Kết thúc, đồng hồ đếm giờ), viên thuốc nổi hiện cả khi vuốt quay lại, và thanh "Đang gọi · chạm để quay lại" ở đầu app.
- Danh bạ: gộp liên hệ trùng tên thành một dòng (nhiều số), nhóm "#" (mã *101#…) xuống cuối, bỏ ngôi sao lặp ở từng dòng.
- Dọn mục thừa: bỏ dòng gợi ý lặp trong màn hình gọi, ẩn nút chọn SIM trên máy một SIM, bỏ viên nhãn xác minh lặp cho số trong danh bạ và đơn vị đã xác minh (đã có dấu tích và dòng phụ).
- Màn hình gọi: ô "Loa tự động" gộp vào "Loa ngoài" (nhấn giữ để bật hoặc tắt), ô mới "Âm lượng" mở thanh chỉnh âm lượng cuộc gọi; phím âm lượng cứng có phương án dự phòng khi hệ thống không đổi âm lượng.
- Viên thuốc nổi: có nền đặc, tự ẩn khi đang ở trong app (đã có thanh "Đang gọi") và hiện khi bạn rời sang màn hình khác.
- Nút SIM ở đầu Nhật ký: mở menu chọn SIM gọi mặc định.
- Bàn phím: một nút "Gọi · SIM n", nhấn giữ để gọi SIM còn lại. Chạm lại tab đang mở để về đầu trang.
- Danh bạ: thanh chữ cái A–Z cuộn nhanh, ảnh đại diện thật.
- Nhật ký: ô tìm kiếm và bộ lọc thu gọn khi cuộn.
- Hướng dẫn 4 bước cấp quyền ở lần mở đầu tiên.
- Cuộc gọi đến: nút "Tin cậy" thêm số lạ vào danh sách bỏ qua mọi chặn. Ghi chú theo người (đã có sẵn) hiện được nhiều chữ hơn.
- Vùng đáy: danh sách chạy dưới thanh điều hướng, có lớp mờ dần thay cho đường cắt cứng.
- CI: bước test chạy chế độ nghiêm ngặt nhưng không chặn việc build APK, có báo cáo test và cảnh báo khi lỗi.
- Ký APK: CI truyền sẵn `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` từ GitHub Secrets (xem mục dưới).

## Việc bạn cần tự làm: đổi khóa ký APK
Khóa hiện tại và mật khẩu nằm công khai trong repo, nên ai cũng có thể ký một APK giả mạo. Đổi khóa nghĩa là người dùng phải **gỡ rồi cài lại** app một lần (chữ ký khác thì không cài đè được).

1. Trên máy tính: `keytool -genkeypair -v -keystore moi.jks -alias dialer -keyalg RSA -keysize 4096 -validity 10000`
2. `base64 -w0 moi.jks` rồi dán kết quả vào GitHub Secret `KEYSTORE_BASE64`.
3. Tạo thêm 3 Secret: `KEYSTORE_PASSWORD`, `KEY_ALIAS` (ví dụ `dialer`), `KEY_PASSWORD`.
4. Chạy lại workflow. CI sẽ ghi đè file khóa bằng khóa mới và ký bằng mật khẩu trong Secrets.
5. Cài thử bản mới. Khi chắc chắn chạy ổn, xóa `app/coloros17-dialer-signing.jks` khỏi repo và bỏ mật khẩu mặc định trong `app/build.gradle.kts`.
6. Lịch sử Git vẫn giữ khóa cũ. Hãy coi khóa cũ là đã lộ và không dùng lại.

## Chưa làm (cần chạy thử trên thiết bị thật hoặc quyết định riêng)
- Tách `MainDialerActivity` (hơn 4.600 dòng) thành từng màn hình, thay luồng `Thread` bằng coroutine.
- Chuyển chữ giao diện sang `strings.xml` để hỗ trợ Việt/Anh.
- Test giao diện trên máy ảo, thử trên nhiều dòng máy (Android 10–15, ColorOS, Samsung, Xiaomi), phát hành thử nghiệm dần.
- Báo cáo spam cộng đồng cần máy chủ riêng.
