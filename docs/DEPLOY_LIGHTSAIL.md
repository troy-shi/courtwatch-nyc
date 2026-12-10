# 部署到 AWS Lightsail（快速版）

一台 Ubuntu 服务器上跑全部：Java 程序、PostgreSQL、照片文件，Caddy 在前面自动申请 HTTPS 证书。
网址先用免费的 `https://<IP 用横线连>.sslip.io`（例：IP `3.85.12.34` → `https://3-85-12-34.sslip.io`）。

## 一、在 AWS 网页上做（只能你自己操作）

1. **注册**：<https://aws.amazon.com> → Create an AWS Account → 邮箱、信用卡、手机验证 → 支持计划选 Basic (Free)。问 Free / Paid plan 时先选 Free plan（用赠金）；Lightsail 若提示不可用，再升级到 Paid plan，赠金照样能用。
2. **保护账号**：右上角账号名 → Security credentials → Assign MFA device（手机验证器 App）。
3. **预算提醒**：搜索 Budgets → Create budget → Monthly cost budget，填 15 美元和邮箱。
4. **建服务器**：<https://lightsail.aws.amazon.com> → Create instance
   - Region：Ohio (us-east-2)（新账号默认只开放这个区）
   - Linux/Unix → OS Only → Ubuntu 24.04 LTS
   - Plan：1 GB 内存，$7/月（带 IPv4；新账号建 2 GB 会被拒绝）
   - 名字：`courtwatch`
5. **固定 IP 和端口**：进入 `courtwatch` → Networking
   - Create static IP，绑定到 `courtwatch`
   - IPv4 Firewall → Add rule → HTTPS (443)；22、80 默认已开
6. **下载 SSH 密钥**：Account → SSH keys → 下载 Ohio 的默认密钥（`.pem`），然后在终端执行一次 `chmod 400 <密钥路径>`。不要放进项目文件夹，也不要发给别人。

## 二、上传并启动（在你的 Mac 上，一条命令）

```bash
deploy/lightsail/deploy.sh <固定IP> <密钥路径>
```

它会：跑测试并打包 → 删掉来源不明的首页照片 → 上传到服务器 → 第一次运行时装好 Java、PostgreSQL、Caddy，生成数据库密码和 pepper（只存在服务器的 `/etc/courtwatch/courtwatch.env`）→ 启动程序。以后改了代码，再跑同一条命令就是更新。`SKIP_TESTS=1` 跳过测试。

## 三、开启手写识别（可选，需要 Anthropic API key）

真实拍的签到单由 Claude Haiku 5.5 识别（`courtwatch.ocr.engine=claude`）：数字和现场码必须完全一致，名字只需相似。合成测试照片仍在服务器本地识别，不调用 API。

1. 在 <https://platform.claude.com> 充值并创建 API key（和 claude.ai 会员分开计费，每张照片约 0.1 美分以内）。
2. 在你自己的终端运行下面这条命令，按提示粘贴 key（输入时不显示，也不会留在命令历史里）：

   ```bash
   ssh -t -i ~/.ssh/courtwatch-lightsail-us-east-2.pem ubuntu@<固定IP> 'read -rsp "Paste API key: " K; echo; printf "ANTHROPIC_API_KEY=%s\nCOURTWATCH_OCR_ENGINE=claude\nCOURTWATCH_OCR_CONFIDENCE_THRESHOLD=0.5\n" "$K" | sudo tee -a /etc/courtwatch/courtwatch.env >/dev/null; sudo systemctl restart courtwatch; echo done'
   ```

3. 关掉识别：删掉 `/etc/courtwatch/courtwatch.env` 里这三行，再 `sudo systemctl restart courtwatch`；照片又回到管理员审核。

## 四、日常操作

| 要做什么 | 命令 |
|---|---|
| 连上服务器 | `ssh -i <密钥路径> ubuntu@<固定IP>` |
| 看程序日志（演示模式下验证码和邮件也在这里） | 连上后 `sudo journalctl -u courtwatch -f` |
| 重启程序 | 连上后 `sudo systemctl restart courtwatch` |
| 暂时关掉网站 | 连上后 `sudo systemctl stop courtwatch`。注意：Lightsail 服务器停机（Stop）也照样计费 |
| 彻底删除、停止计费 | Lightsail 控制台删除服务器，再删除固定 IP（没绑定的固定 IP 要收费） |

## 五、注意

- 默认用**演示模式**（`test1`–`test50`、演示识别、可调时钟），密码写在文档里，公开期间谁都能登录。要正式上线，先改测试密码，或在服务器上把 `SPRING_PROFILES_ACTIVE` 改成 `default` 再重启。
- 程序只监听服务器本机（127.0.0.1），外面只能经过 Caddy 的 HTTPS 访问。
- 数据库和照片都在这台服务器上，没有自动备份；需要时在 Lightsail 里手动建快照（Snapshots）。
