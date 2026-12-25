# AploaMail P0: 通知直达邮件

## 服务端契约（上线版本待核实）

- 邮件数据库 ID 是正 Long，FCM HTTP v1 的 `message.data.mail_id` 必须为十进制字符串，且与 `GET /api/mails/{id}` 一致。不要使用 RFC Message-ID、邮件 UID、subject 或 mailbox_id。
- 推荐 data-only 且 Android priority HIGH（用于及时展示用户可见通知），不设置共用 collapse_key。客户端收到后创建独立通知。若发送 notification+data，Android 后台可由 Firebase SDK 自动展示通知；点击后 data 必须到启动 Activity 的 extras。省略 click_action 或使用 `com.aploa.prismmail.OPEN_MAIL`。不同邮件不要使用相同的通知 tag。
- notification-only 无法定位；若启动 Intent 不带任何可识别 FCM 元数据，客户端甚至无法区分一般启动和通知点击。不得通过猜测最新邮件代替正确 ID。
- 示例（不是线上真实载荷；不记录设备 token 或邮件内容）：

```json
{
  "message": {
    "token": "<test device token>",
    "data": {
      "mail_id": "12345",
      "title": "AploaMail 新邮件",
      "body": "你有新邮件"
    },
    "android": { "priority": "HIGH" }
  }
}
```

## Android 通知分组（模拟器已确认失效边界）

- 一组折叠通知的预览行不等于某一封邮件的通知。Android 生成的摘要可能只携带普通 MAIN/LAUNCHER Intent；点击摘要打开收件箱是系统行为，不能猜测应打开哪封邮件。
- 客户端自行生成通知时采用每条通知独立、随机的不透明 group key；不创建共享摘要。Android 7–14 在设备遵循显式分组时不会自动将这些通知折叠到一个 app 摘要。分组方式仍由系统/设备决定（较新系统可能强制分组）。若出现组，在通知栏先点右侧展开箭头，再点对应子通知。
- Firebase 自动展示的 notification+data 类型在后台未经过应用 builder，应用不能控制其 group。服务端优先使用上述 data-only 合同；若保留混合载荷，必须保证 data.mail_id，并验证展开后的真实单条系统通知点击。
- 证据：合成回归 run 51792225058 的截图证实点击折叠预览打开收件箱；同一个实际通知绑定的 PendingIntent 直接发送可以打开精确邮件详情（仅诊断，绝不计为通知栏点击通过）。新的回归通过实际应用共享通知 builder 创建两封通知，并验证独立点击；另构造分组摘要验证展开后的子通知。真实 FCM 仍需实测。

## 验证

设置 → 推送诊断 → 刷新，最近 20 条事件只包含时间、类型、ID 有效性、活动生命周期、导航序号、HTTP 状态/缓存命中。无原始 ID、账号、地址、token、主题或正文。每次打开详情时记录 cache_hit/cache_miss、request_by_id、response_ok 或错误类别。系统后台展示不经过 onMessageReceived 属正常行为。

真实 FCM 验收：使用隔离测试账号/设备，确认注册成功，分别在应用未运行（非系统强制停止）、后台、前台时发送不同主题测试邮件；点击每个通知核对对应主题和正文、返回收件箱；连续两封分别点击；测试未缓存的目标及服务端已彻底删除的目标。保存脱敏发送端日志（data.mail_id 存在、正整数、与数据库 ID 对应）和客户端诊断，形成端到端证据。不得用本地 PendingIntent、模拟 Intent 或编译测试冒充真实 FCM。测试不要使用生产账号数据或将 token/配置写进日志。

参考：
- https://firebase.google.com/docs/cloud-messaging/android/receive-messages
- https://firebase.google.com/docs/cloud-messaging/customize-messages/set-message-type
- https://developer.android.com/reference/android/app/PendingIntent

- https://developer.android.com/develop/ui/views/notifications/group
