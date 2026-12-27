# Load test đường mua Flash Sale: 1.000 khách tranh 100 suất

Ngày chạy: 2026-12-27. Commit `e9e69aa`, không sửa mã hay cấu hình. Tên tệp nguồn trong bài nằm ở `docs/load-test/ket-qua/20261227-170732/`; `<lần>` là A1, A2, B1, B2, B3 hoặc C.

**Kết quả chính.** 92/92 điểm kiểm đạt (`ket-qua-kiem.json`): không bán vượt, không khách nào giữ hai lượt, Redis và PostgreSQL khớp. Trong ba lần 1.000 khách, 100 suất bán hết sau 1,7 đến 9,0 giây và mọi khách có kết quả cuối sau tối đa 16,4 giây. Từ 300 khách trở lên hệ thống quá tải và trả nhiều 503; phần lớn 503 đến từ api-gateway, không phải từ flashsale-service.

## 1. Môi trường và cách làm

- Một máy: Intel i5-12450HX (12 luồng), RAM 15,7 GiB, Windows 11; Docker 29.8.2 được cấp 12 CPU và 11,7 GiB; k6 2.4.0 chạy bằng container (`moi-truong.json`). Mỗi service một bản.
- Cấu hình mặc định: mỗi khách 2 yêu cầu/giây, dồn 5; Bulkhead đường mua 20 yêu cầu cùng lúc; pool cơ sở dữ liệu 30; giữ suất 5 phút; thanh toán giả lập (`moi-truong.json`).
- Mỗi khách có token riêng, ký sẵn. Mọi khách bắn cùng một mốc. Gặp 503, 429 hoặc lỗi mạng thì chờ 0,3 đến 1 giây rồi thử lại, tối đa 60 giây (`scripts/load-test/purchase.js`).
- Các lần chạy: A1 100 khách, 100 suất; A2 300 khách, 100 suất; B1, B2, B3 1.000 khách, 100 suất (B1 trả tiền 30 đơn); C 200 khách, 500 suất, mỗi khách gửi 8 yêu cầu cùng lúc, mỗi lượt mua 2 suất.
- Không bỏ lần nào. Lần W (50 khách) để nóng máy, đạt mọi điểm kiểm nhưng không tính vào số đo. Bản thử nhanh trước đó đạt 22/22 (`../20261227-165055/ket-qua-kiem.json`).

## 2. Số đo

Nguồn bảng 1 và 2: `<lần>-so-do.json`. Độ trễ không có ngưỡng đạt.

**Bảng 1. Yêu cầu theo kết quả và thời gian của khách**

| | A1 | A2 | B1 | B2 | B3 | C |
|---|---|---|---|---|---|---|
| Tổng yêu cầu | 139 | 633 | 3.159 | 2.754 | 5.477 | 1.705 |
| `201` giữ được suất | 100 (71,9%) | 100 (15,8%) | 100 (3,2%) | 100 (3,6%) | 100 (1,8%) | 200 (11,7%) |
| 409 `SOLD_OUT` | 0 | 200 (31,6%) | 900 (28,5%) | 900 (32,7%) | 900 (16,4%) | 0 |
| 409 `ALREADY_RESERVED` | 0 | 0 | 0 | 0 | 0 | 26 (1,5%) |
| 503 `PURCHASE_BUSY` (flashsale-service) | 39 (28,1%) | 191 (30,2%) | 83 (2,6%) | 231 (8,4%) | 478 (8,7%) | 186 (10,9%) |
| 503 `SERVICE_UNAVAILABLE` (api-gateway) | 0 | 142 (22,4%) | 2.076 (65,7%) | 1.523 (55,3%) | 3.998 (73,0%) | 1.292 (75,8%) |
| 429 | 0 | 0 | 0 | 0 | 0 | 1 (0,1%) |
| Lỗi mạng (hết 15 giây chờ) | 0 | 0 | 0 | 0 | 1 | 0 |
| Thông lượng (yêu cầu/giây) | 81,7 | 140,3 | 498,0 | 496,8 | 334,4 | 758,5 |
| Suất cuối cùng được bán (giây) | 1,7 | 2,6 | 2,4 | 1,7 | 9,0 | 2,2 (bán 400/500) |
| Khách có kết quả cuối: p50 / p95 / lớn nhất (giây) | 0,7 / 1,6 / 1,7 | 2,7 / 3,8 / 4,5 | 4,4 / 6,0 / 6,3 | 3,6 / 4,7 / 5,5 | 10,5 / 13,6 / 16,4 | 1,5 / 2,2 / 2,2 |
| Yêu cầu trung bình mỗi khách | 1,39 | 2,11 | 3,16 | 2,75 | 5,48 | 8,52 |
| Từ giữ suất tới có đơn, p95 (giây) | 1,5 | 1,9 | 2,4 | 1,8 | 3,2 | 2,6 |

Thông lượng gồm cả yêu cầu bị từ chối.

**Bảng 2. Độ trễ một yêu cầu, mili giây: p50 / p95 / p99 / lớn nhất**

| | `201` | `SOLD_OUT` | `PURCHASE_BUSY` | `SERVICE_UNAVAILABLE` |
|---|---|---|---|---|
| A1 | 381 / 727 / 761 / 765 | – | 599 / 634 / 634 / 634 | – |
| A2 | 956 / 2.083 / 2.280 / 2.441 | 591 / 788 / 844 / 904 | 1.307 / 1.905 / 1.974 / 2.022 | 843 / 1.004 / 1.137 / 1.181 |
| B1 | 1.369 / 1.885 / 2.097 / 2.174 | 801 / 1.684 / 2.105 / 2.223 | 1.195 / 1.397 / 1.579 / 1.579 | 738 / 1.250 / 1.350 / 1.489 |
| B2 | 887 / 1.286 / 1.308 / 1.333 | 757 / 1.166 / 1.258 / 1.365 | 863 / 1.149 / 1.230 / 1.310 | 677 / 960 / 1.050 / 1.106 |
| B3 | 3.504 / 6.156 / 7.247 / 7.832 | 970 / 2.300 / 2.807 / 3.511 | 1.568 / 4.745 / 4.988 / 5.128 | 933 / 2.901 / 3.678 / 4.105 |
| C | 43 / 1.156 / 1.226 / 1.249 | – | 934 / 1.089 / 1.121 / 1.132 | 810 / 967 / 991 / 1.004 |

**Bảng 3. CPU cao nhất (%) và bộ nhớ cao nhất (MiB) trong đợt bắn.** 100% là một luồng, cả máy là 1.200%.

| | A1 | A2 | B1 | B2 | B3 | C |
|---|---|---|---|---|---|---|
| Số mẫu dùng được | 2 | 3 | 4 | 4 | 5 | 2 |
| api-gateway | 84 / 504 | 342 / 535 | **547** / 881 | **403** / 892 | **833** / 1.465 | 154 / 1.578 |
| flashsale-service | 91 / 848 | **351** / 866 | 181 / 882 | 169 / 895 | 281 / 906 | 100 / 907 |
| order-service | **277** / 773 | 158 / 785 | 119 / 783 | 113 / 795 | 90 / 796 | **176** / 800 |
| restaurant-service | 143 / 636 | 42 / 636 | 36 / 637 | 60 / 636 | 27 / 636 | 47 / 637 |
| payment-service | 7 / 612 | 27 / 614 | 28 / 614 | 38 / 614 | 14 / 614 | 1 / 614 |
| identity-service | 0 / 628 | 0 / 628 | 24 / 628 | 1 / 629 | 35 / 629 | 0 / 629 |
| discovery-server | 2 / 431 | 10 / 431 | 2 / 432 | 3 / 435 | 6 / 436 | 5 / 437 |
| PostgreSQL | 58 / 173 | 61 / 183 | 49 / 187 | 80 / 189 | 48 / 193 | 57 / 187 |
| Redis | 4 / 11 | 10 / 12 | 12 / 12 | 20 / 13 | 13 / 12 | 10 / 13 |
| Kafka (nhiễu) | 42 / 1.045 | 184 / 1.081 | 149 / 1.098 | 227 / 1.116 | 199 / 1.119 | 14 / 1.047 |
| kafka-ui | 0 / 555 | 0 / 555 | 32 / 555 | 11 / 555 | 0 / 555 | 0 / 555 |
| k6 | 22 / 33 | 63 / 86 | 81 / 272 | 81 / 270 | 247 / 324 | 45 / 118 |

Nguồn bảng 3: tính lại từ `<lần>-docker-stats.csv`, chỉ lấy mẫu có khoảng đo chồng lên đợt bắn. Mốc bắn suy ra từ `<lần>-khach.ndjson`, `<lần>-luot-giu.csv` và `dockerClockMinusHostMs` trong `moi-truong.json`; sai số tối đa khoảng 0,2 giây. Không dùng `maxCpuPercent` trong `<lần>-so-do.json` vì số đó gồm cả mẫu trước lúc bắn. CPU của Kafka lẫn lệnh `kafka-get-offsets` do script gọi nên không dùng để kết luận.

## 3. Kiểm tính đúng

Nguồn: `ket-qua-kiem.json`, `doi-soat.csv`. Mọi lần chạy đều đạt.

| Điểm kiểm | Kết quả |
|---|---|
| 1. Suất còn trên Redis + suất đang giữ = tổng số suất, không âm | Đạt: A1, A2, B1–B3 `0 + 100`; C `100 + 400` |
| 2. `sold_quantity` bằng số suất đang giữ, không vượt tổng | Đạt: 100/100; C 400/500 |
| 3. Mỗi khách tối đa một lượt giữ | Đạt: 100 lượt của 100 khách; C 200 lượt của 200 khách |
| 4. Khách thấy mua được trùng khách có lượt giữ | Đạt, khớp từng khách |
| 5. Mỗi lượt giữ có đúng một đơn trong 60 giây | Đạt: thiếu 0, trùng 0, lạ 0 |
| 6. Outbox gửi hết, không có thông điệp hỏng, kiểm xong trước hạn giữ | Đạt |
| 7. Suất không trả tiền được hoàn đủ | Đạt: về như cũ; B1 còn 70, bán 30 (30 đơn đã trả tiền và được xác nhận) |
| 8. Đối soát khi đóng phiên | Đạt: lệch 0 ở mọi món |
| Mọi khách có kết quả cuối trong 60 giây | Đạt: lâu nhất 16,4 giây (B3) |
| Không có 5xx nào ngoài 503 | Đạt |

## 4. Nhận xét

**Vì sao không bán vượt.** Redis kiểm và trừ suất trong một script Lua nên hai yêu cầu không thể cùng lấy một suất. PostgreSQL chặn thêm bằng ràng buộc `sold_quantity` không vượt tổng số suất và ràng buộc duy nhất: một lượt giữ cho mỗi khách, một đơn cho mỗi lượt giữ.

**Vì sao có 503.** Có hai nguồn khác nhau, và cả hai đều từ chối trước khi trừ suất:

- `PURCHASE_BUSY` là Bulkhead của flashsale-service: đủ 20 yêu cầu đang xử lý thì yêu cầu kế tiếp bị từ chối ngay. Đây là giới hạn có chủ đích.
- `SERVICE_UNAVAILABLE` là của api-gateway: bước kiểm token đã bị thu hồi chưa (`RevocationChecker`) không nhận được trả lời của Redis trong 500 ms. Nhật ký Gateway có đúng 9.031 dòng lỗi này, khớp với k6 ở từng lần chạy, và tất cả đều là hết giờ chờ: 6.113 `TimeoutException`, 2.918 `QueryTimeoutException` (`gateway-dem-loi.txt`).

**Gateway quá tải hay Redis chậm?** Suy luận: Gateway quá tải nên không kịp xử lý trả lời của Redis. Ba căn cứ: Redis dùng nhiều nhất 20% của một luồng còn Gateway tới 833% (bảng 3); flashsale-service dùng chung Redis và cùng thời hạn 500 ms nhưng không có lỗi Redis nào (`gateway-dem-loi.txt`), dù nhận ít yêu cầu hơn nhiều; cả hai đồng hồ 500 ms đều chạy bên trong Gateway. Nhật ký xác nhận lỗi là hết giờ chờ, nhưng không cho biết 500 ms đó mất ở đâu.

**Chỗ nghẽn.** Với 1.000 khách, api-gateway là container dùng nhiều CPU nhất ở cả ba lần, và 55% đến 73% yêu cầu dừng tại đó. Suy luận: chỗ nghẽn đầu tiên là api-gateway. Ở A1, A2 và C, container dùng nhiều CPU nhất là order-service hoặc flashsale-service, nên kết luận này chỉ áp dụng cho mức 1.000 khách.

**B3 chậm hơn hẳn, nguyên nhân chưa rõ.** Suất cuối cùng được bán sau 9,0 giây, so với 2,4 (B1) và 1,7 (B2). Một yêu cầu hết 15 giây chờ; khách đó thử lại và nhận `SOLD_OUT` (`B3-khach.ndjson`). Hai mẫu đầu của B3 có tổng CPU các container khoảng 1.500% và 1.310% (`B3-docker-stats.csv`). Con số vượt 1.200% vì các container không được đo đúng cùng lúc, nhưng cho thấy máy gần như hết CPU. Chưa biết vì sao B1 và B2 không gặp tình trạng này.

**Giới hạn tốc độ bị bỏ qua khi quá tải.** Bộ giới hạn cũng đọc Redis và cho yêu cầu đi qua khi hết giờ chờ. Điều này xảy ra 122 lần: A2 30, B1 5, B2 1, B3 86 (`gateway-dem-loi.txt`). Tính đúng không bị ảnh hưởng vì flashsale-service tự chặn.

**Lần C chứng minh một lượt mỗi khách.** 200 khách gửi 1.600 yêu cầu trong loạt đầu và chỉ có 200 lượt giữ. Lần này **không** chứng minh giới hạn tốc độ: 1.292 yêu cầu đã dừng ở bước kiểm token, trước bộ giới hạn. Chỉ 5 trong 200 khách có hơn 5 yêu cầu qua được bước đó (`C-khach.ndjson`), nên chỉ có một 429. flashsale-service ghi 13 cảnh báo "suất có thể bị kẹt" ở lần này, nhưng không suất nào kẹt: số suất hoàn đủ và đối soát lệch 0. Suy luận: yêu cầu trùng tới khi lượt giữ đầu đã trừ Redis mà chưa ghi xong cơ sở dữ liệu.

## 5. Hạn chế

- k6 và toàn bộ hệ thống chạy trên cùng một máy nên tranh CPU với nhau. Số đo không đại diện cho môi trường triển khai thật.
- Mỗi service chỉ có một bản; chưa đo khi chạy nhiều bản.
- Token được ký sẵn, nên số đo không gồm đăng ký, đăng nhập và identity-service.
- Không đo đường xem phiên `/sessions` (công khai, giới hạn theo địa chỉ IP). Thanh toán là giả lập.
- Mẫu CPU cách nhau 2 đến 4 giây, có lúc 7 giây (B3), nên có thể bỏ sót đỉnh. A1 và C chỉ có hai mẫu.
- Nhật ký chỉ cho tên lỗi, không đo thời gian từng bước trong Gateway.
- Mức 1.000 khách chỉ chạy ba lần và kết quả dao động lớn, nên cần đọc từng lần thay vì lấy trung bình.

## 6. Hướng cải thiện (đề xuất, chưa làm)

- Chạy nhiều bản api-gateway sau một bộ cân bằng tải.
- Giảm chi phí kiểm token ở Gateway. Cần đo riêng từng bước (kiểm chữ ký, đọc Redis) trước khi chọn cách làm.
