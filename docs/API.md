# 接口约定

前端通过 [request](../frontend/src/api.ts) 访问同源相对路径。开发环境由 Vite 转发，课程部署由 Spring Boot 同时提供页面和接口。以下路径均相对于站点根目录。`{id}` 等占位符需要替换为当前环境中的实际编号。

## 调用约定

1. 浏览器保留 HttpOnly 会话 Cookie。写操作先调用 `GET /auth/csrf`，将返回的 `token` 放到 `headerName` 指定的请求头。登录、注册、退出以及忘记密码流程同样需要令牌。登录或退出后重新获取。
2. 登录使用 `application/x-www-form-urlencoded`，头像使用 `multipart/form-data`，其余有请求体的接口使用 JSON。成功响应通常是 JSON，`204` 无正文，头像下载返回图片。
3. 业务时间按北京时间解释。日期格式为 `yyyy-MM-dd`，活动和班次的表单时间格式为 `yyyy-MM-ddTHH:mm`。文中示例日期和编号仅演示格式，联调时应选择有效的将来日期和实际资源。
4. 除公开认证接口外均需登录。`/api/admin/` 下的接口需要管理员权限。错误信息取 `message` 或 `detail`。`400` 表示参数问题，`401` 表示登录失败或会话失效，`403` 表示无权限或令牌失效，`404` 表示记录不可用，`409` 表示状态、时间或名额冲突。遇到冲突先刷新对应记录。
5. 管理列表支持 `includeDeleted=true` 时默认隐藏已删除资源。场馆、场地、器材、活动、志愿岗位和班次的删除均为软删除，恢复使用 `POST`。取消报名、移除头像和撤回申请按各自业务规则处理。

## 账号、资料与权限

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /auth/csrf | 公开，返回 `token` 和 `headerName` |
| POST | /auth/login | 公开，表单字段 `username`、`password` |
| GET | /auth/me | 当前用户的 `id`、`username`、`displayName`、`role`、`hasAvatar` |
| POST | /auth/logout | 注销会话，返回 204 |
| POST | /auth/register | 公开，传 `username`、`displayName`、`password` 和可选 `email`，创建学生账号，返回 201 |
| POST | /auth/recovery/send-code | 公开，传 `username`，符合条件时生成验证码 |
| POST | /auth/recovery/reset | 公开，传 `username`、`code`、`newPassword`，成功返回 204 |
| POST | /auth/password-reset-request | 公开，传 `username` 提交人工重置申请，格式合法时返回 204 |
| GET | /api/profile/password-reset-status | 本人申请状态 `NONE`、`PENDING` 或 `RESOLVED` |
| GET | /api/profile | 本人昵称、邮箱及是否具备自助重置条件 `recoveryReady` |
| PUT | /api/profile | 传 `displayName` 和 `email`，留空或省略邮箱会解除绑定 |
| POST | /api/profile/password | 传 `currentPassword` 和 `newPassword`，成功后需重新登录 |
| GET | /api/profile/avatar | 读取本人 JPEG 头像，未上传时返回 204 |
| POST | /api/profile/avatar | 上传本人头像，文件字段 `avatar`，成功返回 204 |
| DELETE | /api/profile/avatar | 移除本人头像，恢复默认显示 |
| GET | /api/admin/users | 账号列表，含邮箱、角色和 `resetStatus` |
| PUT | /api/admin/users/{id}/role | 传 `role`，取 `STUDENT` 或 `ADMIN`，禁止修改自己的角色 |
| POST | /api/admin/users/{id}/reset-password | 仅限目标为学生，重置为临时密码 `123456`，已有申请标为已处理 |

账号为 3 至 40 位英文字母、数字、点、下划线或短横线，按小写保存。昵称最多 40 字，注册和自设新密码为 8 至 64 位且 UTF-8 编码不超过 72 字节。头像支持 JPEG、PNG，最多 20 MB，每边不超过 8000 像素，总像素不超过 4000 万，保存为 256 × 256 的 JPEG。

**验证码重置。** 仅已绑定邮箱的学生可用。格式合法的申请返回统一 `message`。新签发且开启演示回显时，响应另含 `demoCode`、`maskedEmail` 和 `expiresAt`。默认回显且不实际发邮件，不能据此判断邮件送达。六位数字验证码按字符串提交，10 分钟有效，连续输错 5 次失效。有效记录生成后 60 秒内不重复签发。验证码仅保存 BCrypt 摘要，重置成功后清除并使旧会话失效。

**人工重置。** 学生无论是否绑定邮箱均可申请。重复申请不会新增多条待办。管理员在「用户管理」核实身份后处理，重置操作会使目标学生的旧会话失效。学生使用临时密码登录时会看到改密提示。

## 工作台、统计和系统监控

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/system | 服务器日期 `date` 和本地演示标记 `demo` |
| GET | /api/dashboard | 场馆总数、开放数、预约汇总、近 7 天趋势和最多 5 条 `recentBookings` |
| GET | /api/statistics | 两种角色均可查看全平台汇总，`days` 默认为 7，可选 7 或 30 |
| GET | /api/admin/statistics | 管理员统计，参数和数据结构同上 |
| GET | /api/admin/monitor | 管理员查看 `system`、`traffic`、`today` 三组监控数据 |

工作台的预约按身份筛选，学生只看本人，管理员查看全部。今日有效预约排除已过期和未签到记录。工作台趋势含未过期待审核、已通过和已签到记录。统计页按使用日期汇总全部状态，两处总数可能不同。

| 统计字段 | 口径 |
| --- | --- |
| `startDate`、`endDate`、`daily`、`campuses` | 截至今天的使用日期区间、逐日数量、校区场馆数和预约量 |
| `statuses` | 按已签到、已通过、待审核、未签到、已过期、未通过、已取消统计。每笔预约只记一次 |
| `rates` | 通过率的分子为已通过、已签到及未签到之和，分母再加未通过数。签到率和爽约率的分母均为已签到加未签到。取消率按全部记录计算，过期率按待审核加已过期计算。分母为零时返回 0 |
| `categories`、`venueRanking` | 按运动类型汇总，场馆预约量取前 8 名，`ratio` 为相对榜首的百分比 |
| `repairs`、`loans`、`activities` | 工单状态和类别、借用单状态和库存利用率、已发布活动的报名与容量，均不受 `days` 控制 |
| `reviews` | 累计评价数、平均分、回复率和好评率。4 至 5 星为好评。`venueRatings` 按场馆均分、评价数降序，最后按编号升序取前 8 名，排除已删除场馆 |

`system` 含运行时长、JDK、线程、JVM、数据库连通性及连接池。`traffic` 含在线用户、活跃会话、近 24 小时整点分组和进程累计值。`/api/` 和 `/auth/` 请求中，耗时至少 500 ms 计为慢请求，状态码至少 500 计为错误。`today` 含签到和场地占用、预约、工单、借用、逾期及重置申请等信息。

## 场馆、场地与预约

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/venues | 未删除的场馆，含 `campus`、`campusId` 和开放状态 |
| GET | /api/venues/{id}/courts | 场馆内未删除场地 |
| GET | /api/venues/{id}/slots | 必传 `date`，可选 `courtId`，省略时查询默认场地 |
| GET | /api/admin/venues | 管理列表，可传 `includeDeleted` |
| POST | /api/admin/venues | 新增场馆并创建默认场地 |
| PUT | /api/admin/venues/{id} | 更新场馆资料和开放状态 |
| DELETE | /api/admin/venues/{id} | 检查未结束预约后隐藏 |
| POST | /api/admin/venues/{id}/restore | 恢复场馆 |
| GET | /api/admin/venues/{id}/courts | 场地管理列表，可传 `includeDeleted` |
| POST | /api/admin/venues/{id}/courts | 传 `name`，同馆内唯一 |
| PUT | /api/admin/venues/{id}/courts/{courtId} | 传 `enabled` 开放或暂停 |
| DELETE | /api/admin/venues/{id}/courts/{courtId} | 默认场地和有未结束预约的场地不可删除 |
| POST | /api/admin/venues/{id}/courts/{courtId}/restore | 恢复场地，所属场馆须已恢复 |
| GET | /api/bookings | 学生本人记录或管理员全部记录 |
| POST | /api/bookings | 学生创建预约，成功返回 201 |
| GET | /api/bookings/{id}/events | 本人或管理员查看操作人、动作、前后状态和时间 |
| GET | /api/bookings/{id}/history | 兼容旧版操作历史格式 |
| POST | /api/bookings/{id}/approve | 管理员在开始前通过待审核申请 |
| POST | /api/bookings/{id}/reject | 管理员在开始前拒绝待审核申请 |
| POST | /api/bookings/{id}/cancel | 本人或管理员在开始前取消待审核或已通过预约 |
| POST | /api/bookings/{id}/check-in | 仅预约学生本人，从开始前 15 分钟至结束前签到 |

场馆表单含 `campus`、`name`、`category`、`location`、`description`、`capacity`、`openHour`、`closeHour`、`enabled` 和 `theme`。校区名称与[场馆目录](场馆资料说明.md)一致，运动类型限羽毛球、篮球、游泳、健身、足球、网球，主题限 `court`、`pool`、`studio`、`field`。容量为 1 至 1000，闭馆时间必须晚于开馆时间。

**预约请求示例**（请替换为实际场馆和场地 ID，日期须在今天至今天加 14 天之间，开始时刻晚于当前时间）

```json
{"venueId":1,"courtId":1,"date":"2026-12-15","startHour":10,"durationHours":2,"participants":4,"purpose":"日常锻炼"}
```

羽毛球和篮球的「默认场地」在页面和 CSV 中显示为「1 号场」。场地编号仅用于展示，提交时使用场地接口返回的 `id` 作为 `courtId`。前端逐块查询时段，只有同一块场地连续空闲时才能预约两小时。

`courtId` 可省略。`durationHours` 只能为 1 或 2，人数不超过场馆容量。必须同时满足场地空闲和本人时间不冲突。时段返回 `AVAILABLE`、`BUSY`、`EXPIRED` 或 `CLOSED`，分别表示可预约、已占用、已开始和未开放。

预约响应含 `venueCategory`、`courtId`、`courtName`、`durationHours` 和 `availableActions`。持久状态为 `PENDING`、`APPROVED`、`REJECTED`、`CANCELLED`、`CHECKED_IN`。开始时仍未审核的申请返回 `EXPIRED`，结束时已通过但未签到的记录返回 `NO_SHOW`。`availableActions` 根据权限、状态和时间返回 `approve`、`reject`、`cancel` 或 `check-in` 的可用子集。预约列表可见且无进行中的操作或待确认动作时，每 30 秒刷新。具体释放规则见[预约数据库设计](场地与预约数据库设计.md)。

## 场馆报修

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/repairs | 本人工单 |
| POST | /api/repairs | 学生提交 `venueId`、`title`、`category`、`description` |
| POST | /api/repairs/{id}/cancel | 报修人撤回待受理工单 |
| GET | /api/admin/repairs | 全部工单，含办理人和处理结果 |
| POST | /api/admin/repairs/{id}/accept | 受理工单 |
| POST | /api/admin/repairs/{id}/resolve | 完成处理，传非空 `result`，最多 500 字 |

类型为设施损坏、照明故障、场地卫生或其他问题。标题最多 80 字，描述最多 600 字。待受理 `SUBMITTED` 可撤回为 `CANCELLED`，也可由管理员受理为 `PROCESSING`，最后填写结果并转为 `RESOLVED`。

## 器材与借用单

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/equipment | 器材目录，含总库存 `stock`、可借数 `available` 和启用状态 |
| GET | /api/admin/equipment | 管理列表，可传 `includeDeleted` |
| POST | /api/admin/equipment | 新增器材，传 `venueId`、`name`、`description`、`stock`、`enabled` |
| PUT | /api/admin/equipment/{id} | 同新增字段，不能变更领用场馆，总量不能低于借出量 |
| DELETE | /api/admin/equipment/{id} | 存在待审核、待发放、借用中或待确认归还的单据时拒绝 |
| POST | /api/admin/equipment/{id}/restore | 恢复器材 |
| GET | /api/equipment-loans | 本人借用单和明细 |
| POST | /api/equipment-loans | 学生提交借用单，成功返回 201 |
| POST | /api/equipment-loans/{id}/cancel | 借用人在发放前撤回 |
| POST | /api/equipment-loans/{id}/request-return | 学生对本人借用中的单据申请整单归还 |
| GET | /api/admin/equipment-loans | 全部借用单 |
| POST | /api/admin/equipment-loans/{id}/approve | 待审核转待发放，不扣库存 |
| POST | /api/admin/equipment-loans/{id}/reject | 拒绝待审核或待发放申请 |
| POST | /api/admin/equipment-loans/{id}/issue | 核对归还日和库存，整单发放并扣减库存 |
| POST | /api/admin/equipment-loans/{id}/return | 确认归还，整单恢复库存 |

```json
{"dueDate":"2026-12-18","purpose":"双打训练","items":[{"equipmentId":1,"quantity":2},{"equipmentId":2,"quantity":1}]}
```

归还日限今天至今天加 30 天。同一借用单含 1 至 10 种同场馆器材，同一品种合并为一项。主流程为 `PENDING → APPROVED → ISSUED → RETURN_REQUESTED → RETURNED`。学生申请归还时库存不变，管理员可从 `ISSUED` 或 `RETURN_REQUESTED` 确认。重复归还返回 409。已撤回为 `CANCELLED`，未通过为 `REJECTED`。

## 体育活动

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/activities | 活动列表，含 `status`、`myEnrollment`、`canEnroll`、`canCancel` |
| POST | /api/activities/{id}/enroll | 学生报名，检查发布状态、截止时间、重复报名和名额 |
| DELETE | /api/activities/{id}/enroll | 学生在活动开始前取消本人报名 |
| GET | /api/admin/activities | 管理列表，可传 `includeDeleted` |
| POST | /api/admin/activities | 创建活动 |
| PUT | /api/admin/activities/{id} | 编辑活动，名额不得低于有效报名人数 |
| DELETE | /api/admin/activities/{id} | 有有效报名时拒绝删除 |
| POST | /api/admin/activities/{id}/restore | 恢复活动 |
| GET | /api/admin/activities/{id}/enrollments | 报名名单，含 `active`、报名及取消时间 |
| DELETE | /api/admin/activities/{id}/enrollments/{enrollmentId} | 管理员取消指定报名，保留记录 |

创建和编辑使用 `venueId`、`name`、`description`、`capacity`、`signupDeadline`、`startsAt`、`endsAt`、`published`。名额为 1 至 1000。新设或变更的时间须晚于当前时间，报名截止不得晚于开始，结束必须晚于开始，支持跨天。

活动状态按顺序判断为已结束 `ENDED`、进行中 `ONGOING`、已暂停报名 `HIDDEN`、已截止 `CLOSED`、已满 `FULL` 或报名中 `OPEN`。暂停报名时学生仍能查看。个人报名状态为 `NONE`、`ENROLLED` 或 `CANCELLED`。

## 场馆失物招领

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/lost-found | 按发布时间倒序返回信息，含 `mine`、`manage`、`canApply` |
| POST | /api/lost-found | 学生发布，传 `venueId`、`kind`、`title`、`description`、`occurrenceDate` |
| GET | /api/lost-found/{id}/claims | 发布者和管理员查看全部申请，其他用户仅见本人提交的内容 |
| POST | /api/lost-found/{id}/claims | 学生提交 `proof`，最多 600 字，成功返回 201 |
| POST | /api/lost-found/{id}/claims/{claimId}/decision | 发布者或管理员传 `accept`，布尔值表示确认找回或拒绝 |
| POST | /api/lost-found/{id}/close | 发布者或管理员关闭记录 |

`LOST` 为寻物，`FOUND` 为拾获，发生日期不能晚于今天。只有 `OPEN` 状态可提交，不能向本人发布的记录申请，同一人对同一记录限一次。接受后记录转为 `RETURNED`，关闭后为 `CLOSED`，其余待处理申请一并拒绝。拒绝单条申请不关闭记录。

## 体育志愿服务

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/volunteering | 返回 `positions` 和个人累计 `totalMinutes`。管理员可传 `includeDeleted=true`，学生可传 `mineOnly=true` 查看报名历史 |
| POST | /api/admin/volunteering/positions | 同时创建岗位和至少一个班次，返回岗位 ID |
| POST | /api/admin/volunteering/positions/{id}/shifts | 对已有岗位新增一个班次，传单个班次对象 |
| DELETE | /api/admin/volunteering/positions/{id} | 隐藏岗位及其班次 |
| POST | /api/admin/volunteering/positions/{id}/restore | 恢复岗位，独立删除的班次保持隐藏 |
| DELETE | /api/admin/volunteering/shifts/{id} | 隐藏单个班次 |
| POST | /api/admin/volunteering/shifts/{id}/restore | 恢复单个班次，检查所属场馆、岗位和重复时段 |
| POST | /api/volunteering/shifts/{id}/signup | 学生报名，校验名额、开始时间及本人其他志愿班次冲突 |
| DELETE | /api/volunteering/shifts/{id}/signup | 学生在开始前取消并释放名额 |
| GET | /api/admin/volunteering/shifts/{id}/roster | 报名名单，含状态、确认人及已确认分钟数 |
| POST | /api/admin/volunteering/shifts/{id}/roster/{entryId} | 结束后传 `minutes`，0 表示未到岗，正数不得超过可获时长 |

```json
{
  "venueId": 1,
  "title": "校园羽毛球交流赛检录",
  "description": "核对参赛名单并引导选手入场",
  "shifts": [
    {"startsAt":"2026-12-17T14:00","endsAt":"2026-12-17T15:30","capacity":5,"creditMinutes":75},
    {"startsAt":"2026-12-17T15:30","endsAt":"2026-12-17T17:00","capacity":5,"creditMinutes":90}
  ]
}
```

班次须在未来开始，持续 1 分钟至 24 小时，名额为 1 至 200 人。同一岗位不能重复设置起止时间完全相同的班次。`plannedMinutes` 为实际排班分钟数，`creditMinutes` 是不超过排班时长的正整数上限。确认后状态为 `COMPLETED` 或 `ABSENT`，不允许重复确认。存在 `ENROLLED` 报名时删除对应岗位或班次返回 409，已取消的 `CANCELLED` 及已确认记录可保留在历史中。

## 消息与评价

| 方法 | 路径 | 请求与结果 |
| --- | --- | --- |
| GET | /api/notifications | 本人消息，支持 `page` 和 `unreadOnly`，含 `unreadCount` |
| GET | /api/notifications/unread-count | 未读数 `count`，他人发布且待处理的最大失物编号 `latestLostId`，无记录为 0 |
| POST | /api/notifications/{id}/read | 将本人一条消息标为已读 |
| POST | /api/notifications/read-all | 将本人所有消息标为已读 |
| GET | /api/reviews/eligible-bookings | 学生本人可评价预约，最多 100 条 |
| GET | /api/reviews/mine | 本人评价分页 |
| GET | /api/reviews/{id} | 仅评价本人或管理员可查看详情 |
| GET | /api/venues/{venueId}/reviews | 登录用户查看该场馆的匿名评价和平均分 |
| POST | /api/bookings/{id}/review | 学生提交 `rating` 和 `comment`，成功返回 201 |
| GET | /api/admin/reviews | 全部评价，`unrepliedOnly=true` 仅取未回复评价 |
| PUT | /api/admin/reviews/{id}/reply | 传 `reply`，相同内容重复请求返回原回复，不同内容重复回复返回 409 |

消息和评价分页均从 `page=0` 开始，每页 20 条，返回 `items`、`totalElements`、`totalPages`、`page`。消息项含 `id`、`type`、`title`、`message`、`createdAt`、`readAt`，以及可选关联编号 `bookingId`、`reviewId`、`loanId`、`lostItemId`、`volunteerShiftId`。收件人由服务端决定。

评价仅限本人已签到且使用结束的预约，每笔一次。评分为 1 至 5 的整数，评论与回复均须非空，最多 1000 字。单条评价含 `id`、`bookingId`、`venueId`、`venueName`、`authorName`、`rating`、`comment`、`createdAt`、`reply` 和 `repliedAt`。场馆公开列表中的 `bookingId` 为 null，`authorName` 采用匿名名称，`averageRating` 按该场馆全部评价计算。详见[消息与评价功能说明](消息与评价功能说明.md)。
