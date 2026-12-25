# 邮件附件排查与修复

## 已确认的客户端缺陷

上一版 `Api.parseDetail` 只把附件转换为名称、大小字符串，`DetailScreen` 只显示文字。没有请求附件字节或打开文件的实现。

可访问的 `realLeoKnox/prism-mail` fork 的 `backend/main.py` 定义了：
- 邮件详情 `attachments[]` 的 index、name、content_type、size/size_bytes、download_url；
- Web session 鉴权的 `GET /api/mails/{mail_id}/attachments/{attachment_index}`（零基索引），响应包含 Content-Disposition 和原始二进制字节；
- 邮件不可访问、原始 MIME 缺失或附件索引越界返回 404。

这不是部署中的后端证据：实际服务器版本未确认。客户端不能通过任意 download_url 把会话 Cookie 发送到其他域名，也不得将附件当成 HTML 或外部链接直接打开。

## 修复

使用结构化元数据和显式下载按钮；兼容旧的字符串附件项。构造固定的同源附件路径并鉴权，拒绝重定向、非附件响应；流式写到私有临时文件，成功后保存到用户通过 Android SAF 选定的目录，下载后可选择通过外部应用打开。失败提示区分 404、401、403、其他 HTTP 状态及网络/存储错误。不会通过 WebView 加载或执行附件。若服务器只返回 has_attachments 而不返回详情，显示明确提示。

合成测试用内存 HTTP 拦截器校验实际请求路径、会话 Cookie、返回二进制字节完整性、404/非附件响应拒绝；不代表线上附件服务已验证。

线上验收：使用隔离测试邮箱，发送含有 PDF、图片及中文文件名的测试邮件，确认附件列表、保存与打开、字节长/校验和；使用旧 IMAP 邮件检验原始 MIME 仍存在。另行检查 HTML 内联 cid: 图片或远程图片，不能与 MIME 附件下载混为一谈。
