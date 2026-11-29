# Contributing

感谢参与 chatnext。提交前请确保：

1. 变更聚焦，一个 PR 只做一件事。
2. 新增/修改行为必须附带测试。
3. 不引入内部地址、账号、密钥、客户名或业务词。
4. 不破坏 SSE 契约；新增事件需同步更新契约与前端。
5. 提交信息使用中文或英文均可，需说明“为什么改”。

## 开发

要求 JDK 25、Maven 3.9+。

```bash
export CHATNEXT_TOKEN=dev-token
mvn test
mvn spring-boot:run
```

## 行为准则

参与本项目即表示同意遵守 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。

## 提交签名

本项目使用 DCO（Developer Certificate of Origin）。提交时请使用：

```bash
git commit -s -m "feat: ..."
```

## 代码风格

- Java 25，4 空格缩进。
- 前端使用原生 HTML/CSS/JS，不引入构建链。
- 工具实现必须包含入参 schema 与失败路径说明。

## 安全

请不要在 Issue 中披露安全漏洞，见 [SECURITY.md](SECURITY.md)。
