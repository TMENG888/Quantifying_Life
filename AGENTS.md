# 统计智能体约定

出勤与工资问答必须由模型理解对话并选择工具，执行结果通过 tool 消息返回模型，允许继续调用，最后由模型组织回答。
不得恢复关键词/正则决定统计意图、固定本地统计回复或单次参数提取后直接套模板的路径。
日历与金额工具可使用确定性代码校验参数和精确计算；这不能代替模型编排。模型失败必须显式失败，不降级为固定答案。
改动此链路必须覆盖复杂日期、连续追问、日薪/月薪/年薪、缺失数据和参数错误反馈，并记录实际模型评测结果。

# GitHub 交付约定

用户已要求：每次知时 App 更新完成后，将对应源码与 APK 发布到 GitHub，替代微信文件传输助手。后续无需重复询问是否发布；不再默认发送微信。

- 仓库：`https://github.com/TMENG888/Quantifying_Life`，分支 `main`。
- 更新版本号、说明和必要测试后，使用原有本地签名生成 APK，验证对应功能。
- 检查发布源码，不纳入密钥、签名文件、用户记录、数据库、构建缓存或本机配置。
- 将已核对源码提交后，调用 `tools/publish-github.ps1 -BuiltApk <已测试APK> -NotesFile <版本说明> -OutputDirectory <E盘交付目录>`。该脚本要求工作区干净、验证 APK 版本/签名/资源后推送源码，并先上传草稿 Release，校验文件哈希再公开发布。
- APK 作为 `v<版本号>` Release 的附件，不提交 APK 二进制到源码仓库。版本附件 `zhishi-<版本号>.apk` 与固定附件 `zhishi-latest.apk` 必须是同一个已测试文件。
- 固定下载入口：`https://github.com/TMENG888/Quantifying_Life/releases/latest/download/zhishi-latest.apk`。
- 验证 Release 对应源码提交、已公开、附件可下载；最终回复提供 Release 和固定下载链接。失败时如实说明并提供本地 APK，不声称已经发布；不得覆盖不同内容的已发布版本。
- 保持本地签名，不上传签名私钥或模型 API Key 到 GitHub / Actions。
