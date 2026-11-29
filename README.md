# GEO Monitor

GEO 监测与运营平台的一期文档和前端原型。

| 内容 | 路径 |
| --- | --- |
| 一期需求说明 | [docs/一期需求说明.docx](docs/一期需求说明.docx) |
| 系统开发说明 | [docs/系统开发说明.docx](docs/系统开发说明.docx) |
| 建设工作计划 | [docs/建设工作计划.docx](docs/建设工作计划.docx) |
| 前端原型 | [outputs/geo-ui-demo/index.html](outputs/geo-ui-demo/index.html) |

原型可在浏览器本地打开，使用静态示例数据。

## 版本管理

V1.5 是首个 Git 基线。日常维护使用 `docs/` 下的固定文件名。发布文档版本时，在同一次提交中同步三份文档的内部版本号，并给该提交打 Git 标签（例如 `v1.5`）。通过标签查看或取回对应版本的完整文档和原型。
Git 启用前的 Word 文档中记录了按文件名归档版本的流程。自 V1.5 基线提交起，以本节的 Git 版本管理流程为准。

## 本地启动

开发环境使用 JDK 17、Maven 3.9、Node.js 22.12+ 和 npm。

在仓库根目录打开两个终端。后端：

```powershell
cd backend
mvn spring-boot:run
```

前端：

```powershell
cd frontend
npm ci
npm run dev
```

打开 Vite 打印的本地地址（默认 `http://127.0.0.1:5173`）。工作台通过 Vite 代理访问后端的 `/api/v1/health`。后端默认监听 `127.0.0.1:8080`。如调整后端端口，请同时设置 `GEO_SERVER_PORT` 和前端的 `GEO_API_TARGET`。

构建命令分别为 `mvn package` 和 `npm run build`，在各自目录运行。工程骨架可直接启动，MySQL、Redis、登录和品牌业务接入后另行配置。
