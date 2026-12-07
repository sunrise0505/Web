# 接口约定

开发环境通过 Vite 代理，生产环境由 JAR 同源提供网页。成功返回 JSON；失败返回 HTTP 状态及 `message` 或 Problem Detail 的 `detail`。日期使用 `yyyy-MM-dd`，业务时区为 Asia/Shanghai。

认证采用 HttpOnly Session Cookie；前端不存储密码或令牌到 localStorage。修改请求必须先取得 CSRF token，登录后以及退出后要重新获取。

| 方法 | 路径 | 功能与权限 |
| --- | --- | --- |
| GET | /auth/csrf | 获取 token、headerName，无需登录 |
| POST | /auth/login | 表单编码的 username、password；需要 CSRF token |
| GET | /auth/me | 当前用户，不返回密码哈希 |
| POST | /auth/logout | 退出登录，清除 Session |
| GET | /api/system | 当前日期、是否本地演示 |
| GET | /api/dashboard | 全部统计或当前学生统计 |
| GET | /api/venues | 场馆列表，登录后访问 |
| GET | /api/venues/{id}/slots?date=2026-10-27 | 指定日期的整点时段及状态 |
| POST | /api/bookings | 学生提交预约；管理员调用返回 403 |
| GET | /api/bookings | 学生自己的预约；管理员全部预约 |
| POST | /api/bookings/{id}/cancel | 本人或管理员，开始前取消 |
| POST | /api/bookings/{id}/approve | 管理员在时段开始前通过待审核预约 |
| POST | /api/bookings/{id}/reject | 管理员在时段开始前拒绝待审核预约 |
| POST | /api/bookings/{id}/check-in | 仅预约学生本人，在签到时间窗内签到；管理员返回 403 |
| POST | /api/admin/venues | 管理员新增场馆 |
| PUT | /api/admin/venues/{id} | 管理员修改场馆 |
| GET | /api/venues/{id}/courts | 场馆内的场地列表 |
| GET | /api/venues/{id}/slots?date=2026-10-27&courtId=1 | 查询选中场地的状态，省略 courtId 时查询默认场地 |
| POST | /api/admin/venues/{id}/courts | 新增场地，参数 `{name}` |
| PUT | /api/admin/venues/{id}/courts/{courtId} | 开放或暂停场地，参数 `{enabled}` |
| GET | /api/bookings/{id}/events | 管理员或预约本人查看操作记录 |
| GET | /api/notifications?page=0&unreadOnly=false | 当前账号消息分页及未读总数 |
| GET | /api/notifications/unread-count | 当前账号未读消息数量 `{count}` |
| POST | /api/notifications/{id}/read | 当前账号的单条消息设为已读，返回 204 |
| POST | /api/notifications/read-all | 当前账号全部消息设为已读，返回 204 |
| GET | /api/reviews/eligible-bookings | 学生本人可评价预约，最新 100 条 |
| GET | /api/reviews/mine?page=0 | 学生本人评价分页 |
| GET | /api/reviews/{id} | 本人或管理员查看单条评价，用于消息直达 |
| GET | /api/venues/{id}/reviews?page=0 | 登录用户查看场馆评价分页及平均分 |
| POST | /api/bookings/{id}/review | 学生提交本人已签到且已结束预约的评价，返回 201 |
| GET | /api/admin/reviews?page=0&unrepliedOnly=false | 管理员评价列表，支持待回复筛选 |
| PUT | /api/admin/reviews/{id}/reply | 管理员首次回复；相同内容重复请求幂等，不同内容返回 409 |

预约请求示例：

```json
{"venueId":1,"date":"2026-10-27","startHour":18,"durationHours":2,"participants":4,"purpose":"羽毛球双打练习"}
```

预约请求也可携带 `courtId`，省略时选择默认场地。场馆列表返回 `campusId`，预约响应返回 `courtId` 和 `courtName`。

所有修改请求在 `headerName` 对应的请求头中携带 CSRF `token`。POST 登录使用 `application/x-www-form-urlencoded`，其他带请求体的接口使用 `application/json`。

时段状态：`AVAILABLE` 可预约、`BUSY` 已占用、`EXPIRED` 已开始、`CLOSED` 场馆未开放。

预约状态：`PENDING` 待审核、`APPROVED` 已通过、`REJECTED` 未通过、`CANCELLED` 已取消、`CHECKED_IN` 已签到。到开始时间仍未审核的申请返回 `EXPIRED`（已过期），释放该预约中仍未开始的时段。预约结束后，已通过却未签到的记录返回 `NO_SHOW`（未签到）。这两个状态在查询时计算，无需更新数据库字段或迁移旧数据。

预约响应包含 `availableActions`，由服务端按当前身份、状态和签到时间窗计算，取值为 `approve`、`reject`、`cancel`、`check-in`。首页 `recentBookings` 最多返回五条记录，字段与完整列表一致。首页待审核和今日有效预约排除已过期申请，今日有效预约也排除未签到记录；七日统计包含已通过但未签到的预约。客户端每 30 秒刷新可见列表，操作成功后立即更新；实际提交仍会由服务端重新校验权限和时间。

场馆请求字段：`campus`（所属校区，必填）、`name`、`category`、`location`、`description`、`capacity`、`openHour`、`closeHour`、`enabled`、`theme`。运动类型限羽毛球/篮球/游泳/健身/足球/网球，封面风格限 court/pool/studio/field。

常见失败：400 参数不合法，401 未登录，403 无权限或 CSRF 失效，404 记录不存在，409 场馆时段被占用、本人预约时段重叠或预约状态冲突。禁止将 409 视为提交成功。

`durationHours` 为必填整数，只能为 1 或 2。预约区间不能超过关闭时间，且区间中的每个小时都必须空闲；签到截止时间按整个预约的结束时间计算。预约响应包含相同字段，列表显示完整起止时间。旧预约通过迁移赋值为 1 小时。

场馆列表响应增加 `campus`。校区可选中心、洪家楼、趵突泉、千佛山、兴隆山、软件园、威海、青岛，名称均以“校区”结尾。前端将校区筛选与运动类型、搜索、开放状态组合使用。

## 消息与评价

消息分页返回 `{items,totalElements,totalPages,page,unreadCount}`；每条消息包含 `id,type,title,message,bookingId,reviewId,createdAt,readAt`，未读时 `readAt` 为 null。接收者由服务器决定，客户端不能指定；只能读取或修改自己的消息，消息的关联业务也会再次校验权限。

评价请求为 `{"rating":5,"comment":"场地整洁，使用体验很好"}`，评分必须是 1～5 的整数；评价和回复内容去除首尾空格后不可为空，长度不超过 1000 字。回复请求为 `{"reply":"感谢反馈，我们会继续维护场地"}`。

评价响应包含 `id,bookingId,venueId,venueName,authorName,rating,comment,createdAt,reply,repliedAt`。`authorName` 作匿名处理，场馆公开评价中 `bookingId` 为 null。分页返回 `{items,totalElements,totalPages,page,averageRating}`，场馆评价的 `averageRating` 表示该场馆全部评价的平均分，个人和管理列表中为 null。分页从 0 开始，每页 20 条。

每条预约仅允许一次评价；学生不能评价他人、未签到或尚未结束的预约。新消息、评价与回复均存入数据库，消息已读状态不会随退出登录丢失。签到提醒和回复通知按业务事件去重，具体规则及迁移步骤见 `消息与评价功能说明.md`。
