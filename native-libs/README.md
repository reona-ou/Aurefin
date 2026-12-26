# Native Libraries (`libmpv`)

本目录按平台架构存放原生动态库（大型二进制默认由 `.gitignore` 忽略，建议在本地开发或 CI 构建时下载注入）：

- `win-x64/libmpv-2.dll`：Windows x64 版 `libmpv`（推荐 shinchiro `mpv-winbuild-cmake` x86_64 release）
- `win-arm64/libmpv-2.dll`：Windows ARM64 版 `libmpv`（原生 aarch64 构建，供 `windows-11-arm` 打包）
