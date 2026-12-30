# Kết quả đo ba cách trừ kho

## Môi trường

- Bắt đầu: 2026-12-30 19:39:40 +07:00; chạy trong 345 giây (gồm cả làm nóng)
- Commit: `cce68eb173b9569b1286e7169ebd67810b757ca7`
- Thay đổi chưa commit trong flashsale-service/ và database/: `?? flashsale-service/src/test/java/vn/giaodoan/flashsale/benchmark/`
- CPU: 12th Gen Intel(R) Core(TM) i5-12450HX, 12 luồng xử lý
- RAM: 15.7 GiB
- Docker: 12 CPU, 11.7 GiB RAM
- Hệ điều hành: Windows 11
- Java: Java HotSpot(TM) 64-Bit Server VM 21.0.12+7-LTS-205
- PostgreSQL: 16.15 (Debian 16.15-1.pgdg13+2) (container riêng; fsync=on, synchronous_commit=on, shared_buffers=128MB)
- Redis: 8.10.3 (container riêng)

## Tham số và cách đo

- Mỗi vòng: 1000 khách khác nhau, mỗi khách một yêu cầu mua 1 suất, tranh 100 suất; 200 luồng cùng xuất phát, lấy
  yêu cầu từ một hàng đợi chung; món mới cho mỗi vòng.
- Pool kết nối PostgreSQL: 30. Mức cô lập: READ COMMITTED.
- Làm nóng 5 vòng mỗi cách (bỏ kết quả), đo 30 vòng mỗi cách.
- Ba cách xen kẽ trong từng vòng, thứ tự lần lượt theo đủ 6 hoán vị: 123, 231, 312, 132, 321, 213 rồi lặp lại
  (1 = KHONG_KHOA, 2 = KHOA_DONG, 3 = LUA); vòng thứ n dùng hoán vị thứ (n - 1) % 6, đếm từ 0.
- KHONG_KHOA: SELECT, UPDATE bằng giá trị đã đọc cộng 1, INSERT trong một giao dịch.
- KHOA_DONG: như trên, SELECT ... FOR UPDATE.
- LUA: script RESERVE của hệ thống trên Redis; giữ được suất thì UPDATE cộng 1 và INSERT trong một giao dịch.
- Độ trễ: `System.nanoTime` quanh từng yêu cầu, gồm cả lúc chờ lấy kết nối. Phân vị theo hạng gần nhất.
- Thời gian một vòng: từ lúc thả các luồng tới lúc yêu cầu cuối cùng xong; yeu_cau_moi_giay = 1000 / thời gian đó.
- ban_vuot = số dòng bench_reservations - 100.

## Tổng hợp

Trung vị, nhỏ nhất, lớn nhất tính trên 30 vòng đo. Hai cột cuối là trung vị.

| cach | ban_vuot trung vị | nhỏ nhất | lớn nhất | yeu_cau_moi_giay trung vị | nhỏ nhất | lớn nhất | p95_ms trung vị | nhỏ nhất | lớn nhất | p95_thanh_cong_ms | p95_het_suat_ms |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| KHONG_KHOA | 900.0 | 900 | 900 | 194.1 | 160.4 | 239.8 | 2770.3 | 2209.1 | 5213.6 | 2770.3 | - |
| KHOA_DONG | 0.0 | 0 | 0 | 273.7 | 136.5 | 308.1 | 2946.9 | 2234.8 | 6406.6 | 552.8 | 3044.5 |
| LUA | 0.0 | 0 | 0 | 1948.7 | 1062.5 | 2227.3 | 265.6 | 223.0 | 597.3 | 490.0 | 31.2 |

Số vòng có yêu cầu hết suất (p95_het_suat_ms chỉ tính trên các vòng này): KHONG_KHOA 0/30, KHOA_DONG 30/30, LUA 30/30.

Số đo từng vòng: [ket-qua-tung-vong.csv](ket-qua-tung-vong.csv).
