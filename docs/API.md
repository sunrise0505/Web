# 接口约定

开发环境通过 Vite 代理，生产环境由 JAR 同源提供网页。成功返回 JSON；失败返回 HTTP 状态及 `message` 或 Problem Detail 的 `detail`。日期使用 `yyyy-MM-dd`，业务时区为 Asia/Shanghai。

认证采用 HttpOnly Session Cookie；前端不存储密码或令牌到 localStorage。修改请求必须先取得 CSRF token，登录后以及退出后要重新获取。

| 方法 | 路径 | 功能与权限 |
| --- | --- | --- |
| GET | /auth/csrf | 获取 token、headerName，无需登录 |
| POST | /auth/login | 表单编码的 username、password；需要 CSRF token |
| GET | /auth/me | 当前用户，不返回密码哈希 |
| POST | /auth/logout | 退出登录，清除 Session |
| POST | /auth/register | 学生自助注册，无需登录 |
| POST | /auth/recovery/send-code | 申请重置验证码，无需登录；恒返回 200 与统一文案 |
| POST | /auth/recovery/reset | 凭验证码重置密码，无需登录；成功后注销该账号已有会话 |
| GET | /api/system | 当前日期、是否本地演示 |
| GET | /api/dashboard | 全部统计或当前学生统计 |
| GET | /api/statistics?days=7 | 预约与校园服务统计，`days` 只能为 7 或 30 |
| GET | /api/admin/statistics?days=7 | 同上，仅管理员 |
| GET | /api/admin/monitor | 系统监控指标，仅管理员 |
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
| GET | /api/notifications?page=0&unreadOnly=false | 当前账号消息分页及未读总数，失物消息返回 `lostItemId`，志愿报名消息返回 `volunteerShiftId` 供管理员定位班次 |
| GET | /api/notifications/unread-count | `count` 为未读消息数，`latestLostId` 为他人发布的待处理失物最大 ID，无记录返回 0 |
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

## 数据统计与系统监控

`GET /api/statistics?days=7|30` 按预约使用日期汇总，`days` 只接受 7 或 30，其他值返回 400。响应在原有 `startDate / endDate / daily / campuses` 之外增加五组数据：

- `statuses`：七种状态的互斥分布，顺序固定为 `CHECKED_IN`、`APPROVED`、`PENDING`、`NO_SHOW`、`EXPIRED`、`REJECTED`、`CANCELLED`，每项含 `count` 与 `share`。过期和未签到由查询时刻推算，并从 `PENDING`、`APPROVED` 的落库计数中扣除，因此各状态之和等于区间预约总数。
- `rates`：通过率、签到率、爽约率、取消率、过期率，均为百分比，保留一位小数。分母为 0 时返回 0。
- `categories`：按场馆运动类型统计的预约量与占比。
- `venueRanking`：预约量前 8 的场馆，`ratio` 为相对榜首的百分比。
- `repairs / loans / activities / reviews`：报修工单状态与类别分布、器材借用状态与库存借出率、活动发布数与报名满员率、评价平均分与回复率、好评率。

`GET /api/admin/monitor` 仅管理员可访问，学生返回 403，未登录返回 401。响应分三组：

- `system`：进程运行时长、JDK 版本、线程数、JVM 堆内存用量与占比、非堆内存、当前 profile、数据库探活结果与耗时、Hikari 连接池的活跃/空闲/总连接数与等待线程数。
- `traffic`：在线用户数与活跃会话数、24 小时与启动以来的请求量、错误数、慢请求数（超过 500 ms）、平均响应耗时、错误率，以及 `hourly` 数组给出最近 24 个整点小时的逐小时明细。
- `today`：当日预约量、签到率、场地占用率（已占用时段 / 全部可预约时段）、待审核预约、待受理与处理中的报修、待审核与待发放的器材借用、待处理的密码重置申请、账号总数。

接口访问指标由 `RequestMetricsFilter` 在内存中按整点小时聚合，保留最近 24 小时，不落库；进程重启后重新累计。静态资源请求不计入。

## 志愿岗位和班次

`POST /api/admin/volunteering/positions` 接收 `venueId`、`title`、`description` 和非空的 `shifts` 数组。岗位与所有班次一起保存，返回岗位 ID。使用 `POST /api/admin/volunteering/positions/{id}/shifts` 可继续添加单个班次。

每个班次包含北京时间 `startsAt` 和 `endsAt`、招募人数 `capacity`（1 至 200 人）和可获志愿分钟数 `creditMinutes`（正整数）。开始时间须晚于当前时间，单班持续 1 分钟至 24 小时。同一岗位不能重复设置起止时间完全相同的班次。

`DELETE /api/admin/volunteering/positions/{id}` 隐藏岗位及其班次，`DELETE /api/admin/volunteering/shifts/{id}` 仅隐藏单个班次。有未处理的报名时返回 409。向相应路径追加 `/restore` 后发起 POST 恢复。恢复岗位不会同时恢复独立删除的班次。

`GET /api/volunteering` 默认排除已删除的招募信息。管理员传 `includeDeleted=true` 可查看删除标记，学生传 `mineOnly=true` 可查看本人报名历史（含已删除的岗位及班次）。删除不影响已确认的累计时长。

`GET /api/volunteering` 返回班次总分钟数 `plannedMinutes` 和可获分钟数 `creditMinutes`。可获分钟数不超过总分钟数。班次结束后管理员可确认 0 至 `creditMinutes` 分钟，只有确认后的时长计入学生累计值。

## 体育活动时间

管理员新建和编辑活动时，`POST /api/admin/activities` 和 `PUT /api/admin/activities/{id}` 要求提供 `signupDeadline`、`startsAt`、`endsAt`，按北京时间填写，例如 `2026-12-20T16:00`。报名截止不能晚于开始，结束必须晚于开始。新增或变更的时间须晚于当前时间。校验失败返回 HTTP 400。

学生和管理员列表均返回三个时间。到达报名截止时停止接受报名，到达开始时间显示“进行中”（`ONGOING`），到达结束时间显示“已结束”（`ENDED`）。

## 器材归还与借用消息

- 学生对自己已发放的借用单调用 `POST /api/equipment-loans/{id}/request-return`。状态从 `ISSUED` 变为 `RETURN_REQUESTED`，整单待确认，库存不变。重复申请返回 409。
- 管理员清点器材后调用 `POST /api/admin/equipment-loans/{id}/return`。接受借用中和待确认归还两种状态，确认后变为 `RETURNED`，库存只恢复一次。
- 消息列表中的器材消息包含 `loanId`。管理员收到借用申请、撤回和归还申请，学生收到审核结果、发放和归还确认。消息链接使用 `/#/equipment?loanId={id}`，学生只能查看自己的借用单。

## 消息与评价

消息分页返回 `{items,totalElements,totalPages,page,unreadCount}`；每条消息包含 `id,type,title,message,bookingId,reviewId,loanId,createdAt,readAt`，未读时 `readAt` 为 null。接收者由服务器决定，客户端不能指定；只能读取或修改自己的消息，消息的关联业务也会再次校验权限。

评价请求为 `{"rating":5,"comment":"场地整洁，使用体验很好"}`，评分必须是 1～5 的整数；评价和回复内容去除首尾空格后不可为空，长度不超过 1000 字。回复请求为 `{"reply":"感谢反馈，我们会继续维护场地"}`。

评价响应包含 `id,bookingId,venueId,venueName,authorName,rating,comment,createdAt,reply,repliedAt`。`authorName` 作匿名处理，场馆公开评价中 `bookingId` 为 null。分页返回 `{items,totalElements,totalPages,page,averageRating}`，场馆评价的 `averageRating` 表示该场馆全部评价的平均分，个人和管理列表中为 null。分页从 0 开始，每页 20 条。

每条预约仅允许一次评价；学生不能评价他人、未签到或尚未结束的预约。新消息、评价与回复均存入数据库，消息已读状态不会随退出登录丢失。签到提醒和回复通知按业务事件去重，具体规则及迁移步骤见 `消息与评价功能说明.md`。

## 自助重置密码

`POST /auth/recovery/send-code` 接收 `{"username":"student"}`。账号不存在、不是学生或未绑定邮箱时，服务端不做任何处理；无论哪种情况都返回 200 和相同的 `message`，不向客户端暴露账号是否存在，避免被用于枚举账号。已绑定邮箱时生成 6 位数字验证码，10 分钟内有效。

`POST /auth/recovery/reset` 接收 `{"username":"student","code":"123456","newPassword":"新密码"}`，校验通过返回 204，并让该账号已登录的会话立即失效。验证码错误、过期或已被使用都返回 400 和统一文案 `验证码不正确或已失效，请重新申请`。

安全约束：

- 验证码只保存 BCrypt 摘要，数据库中不出现明文。
- 连续输错 5 次后验证码作废，需重新申请；错误次数与验证码在同一事务提交。
- 同一账号 60 秒内不重复生成验证码。
- 账号必须已绑定邮箱才能自助重置；`GET /api/profile` 的 `recoveryReady` 表示该前提是否满足。
- 管理员的 `POST /api/admin/users/{id}/reset-password` 保留为人工兜底，仅用于未绑定邮箱的学生，生成的是临时密码 `123456`。

演示与验收：默认 `app.recovery.demo-echo=true`，`send-code` 的响应会额外返回 `demoCode`、`maskedEmail` 和 `expiresAt`，便于在没有邮件服务的环境下走通全流程。配置 `app.recovery.mail-enabled=true` 并提供 `spring.mail.*` 后，验证码改为真实邮件投递，此时应把 `demo-echo` 设为 `false`。
