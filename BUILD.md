# TideLedger 0.42.0（V68）构建

> dev 构建版本：0.42.0-dev.6（V74）。

Android 包名为 `com.tideledger.mobile`，最低 API 26，目标 API 34。游戏使用 Java、OpenGL ES 3 和 C++ JNI。源码附带 V25 开发签名密钥和 Android 资源载体，可在 ARM64 Ubuntu proot 中使用宿主 Clang 交叉编译。

## 工具链

| 工具 | 默认路径或命令 |
| --- | --- |
| JDK 21、宿主 C++20 编译器 | `java`、`c++` |
| Clang 18、LLD、着色器校验 | `clang++`、`ld.lld`、`glslangValidator` 或支持无界面 GLES 的 Mesa |
| Python 3 | `python3` |
| Android platform 34 | `/root/workspace/tools/sdk/platform/android.jar` |
| D8 8.3.37 | `/root/workspace/tools/sdk/bt/r8-8.3.37.jar` |
| Android Build Tools 的 apksigner | `/root/workspace/tools/sdk/bt/apksigner.jar` |
| NDK r27c | `/root/workspace/tools/android-ndk-r27c` |

`TIDELEDGER_TOOLS` 可指向另一套相同目录结构。完整 Linux NDK 的编译器可在 x86-64 Linux 上直接使用。ARM64 Ubuntu proot 使用系统 Clang 和 LLD。独立路径可通过 `TIDELEDGER_ANDROID_JAR`、`TIDE_D8_JAR`、`TIDELEDGER_APKSIGNER` 和 `NDK_ROOT` 指定。`TIDELEDGER_HOST_CXX`、`TIDELEDGER_ANDROID_CXX` 和 `TIDELEDGER_ANDROID_LD` 可指定宿主测试编译器、交叉编译器和链接器。

## 编译与复验

在解压后的源码根目录执行

```bash
set -o pipefail
bash build.sh --verify-rebuild 2>&1 | tee TideLedger-0.42.0-build.log
```

输出为 `build/TideLedger-0.42.0-Android.apk`。重建模式使用两个独立临时目录，从 Java 和 C++ 源码分别编译，签名后逐字节比较。比较及签名证书核对成功后才发布 APK 到输出目录。跨机器比较时使用相同版本的 JDK、D8、apksigner、Clang、LLD、NDK、Python 和 zlib。

`android-resources/` 来自 V25 包的编译清单、资源表与图标。打包每次重新写入版本号和运行时资源，并加入本轮编译的 Java DEX 与 ARM64、x86-64 原生库。资源载体内的清单结构、图标路径或资源 ID 如果变更，需要通过 Android Build Tools 重新生成。覆盖 V25 时使用同一包名与 `keys/tideledger-dev.p12`（alias 为 `tideledger`）。构建会对照 V25 签名证书的 SHA-256 指纹。

## 宿主校验

```bash
bash build.sh --host-tests
```

校验版本号、快照布局和模型数据。运行启用断言的 Java 单测和三套 C++ 回归。八组着色器（世界/天空/阴影/雨，以及后处理四段 bright/blur/composite/final）通过 `glslangValidator` 或可用的 EGL OpenGL ES 3 环境编译并链接。

后处理链的宿主预览：`python3 TideLedgerAndroid/tools/preview/post/postcheck.py`，用合成 HDR 场景输出前后对比图与统计（`tools/preview/post/out/`）。
世界材质预览：`python3 TideLedgerAndroid/tools/preview/material/material_check.py`，用真实 world.frag 与 PBR 贴图对比两版材质（`tools/preview/material/out/`）。

## 存档与地图

- 存档位于应用私有目录的 `locker-v1.dat`，V38 的存档读取与写入格式保留原样，旧档仍通过现有迁移逻辑读取。设备和撤离授权每局重新生成。
- 快照固定为 8192 个 float。C++ 的 `raid.hpp`、Java 的 `Snapshot.java` 和 JNI 门面 `Core.java` 共享同一布局。
- C++ `terrain.cpp` 生成地表并查询碰撞高度，`district.cpp` 定义每图外区的互动、步行面、战利品和巡逻点。贴图和模型已经随源码提供。重制程序化资产时可运行 `TideLedgerAndroid/tools/landscape_assets.py`，它需要 NumPy 和 Pillow。V39 的结构、制服与 PBR 贴图由 `TideLedgerAndroid/tools/joined_assets.py` 生成。

三张地图的贴图和静态网格均随源码提供。V41 材质来源见 `Art-Sources-0.20.5.md`。V42 新增后处理与光照，见 `RELEASE-0.21.0.md`。导入与材质回归脚本位于 `TideLedgerAndroid/tools/`。

在具有 NumPy 和 Pillow 的环境运行 `python3 -B TideLedgerAndroid/tools/scan_surfaces.py`，可检查已入包的 PBR 尺寸、两轴边界和法线长度。
