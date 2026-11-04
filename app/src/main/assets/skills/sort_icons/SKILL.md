---
name: sort_icons
version: 1.0.0
description: 排序桌面图标（桌面应用快捷方式、文件夹、小部件）：按名称（NAME 字母序）、类型（TYPE，应用→快捷方式→文件夹→小部件，组内按名称）、安装时间（TIME，最新安装在前）把工作区图标重新整齐排列，通过桌面 launcher 应用 com.android.launcher3 暴露的 AppFunction sortWorkspace 实现，Dock（底部热座）保持不变；例如“把桌面图标按时间排序”“把图标按名称排序”“按类型整理桌面图标”
tags:
  - launcher
  - desktop
  - home
  - sort
  - icons
  - appfunctions
functions:
  - sortWorkspace
inputs:
  mode: 排序方式（必填）：NAME（按名称字母序）/ TYPE（按类型，应用→快捷方式→文件夹→小部件，组内按名称）/ TIME（按安装时间，最新安装在前、时间未知的排最后）；例如“按名称排序”填 NAME、“按类型整理”填 TYPE、“把图标按时间排序”填 TIME
steps:
  - id: check_platform
    type: check
    check: appfunctions
    description: 检查 AppFunctionManager 与 EXECUTE_APP_FUNCTIONS 权限
  - id: sort_workspace
    type: function
    function: com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions#sortWorkspace
    description: 按所选排序方式（mode）排序桌面图标（mode 必填：NAME / TYPE / TIME）
    inputs:
      mode: "$input.mode"
  - id: report
    type: report
    template: "桌面图标排序结果：${sort_workspace.output}"
---

# sort_icons — 桌面图标排序（按名称 / 类型 / 安装时间）

## 目的

当用户想让智能体整理桌面、把图标重新排序（例如「把桌面图标按时间排序」「把图标按名称
排列」「按类型整理桌面图标」）时，本 Skill 负责：

1. 先通过权限守卫检查平台 AppFunctionManager 是否可用、调用方是否持有
   `android.permission.EXECUTE_APP_FUNCTIONS`；
2. 通过 AppFunctionDispatcher 跨应用调用 `com.android.launcher3` 的
   `androidx.appfunctions.service.PlatformAppFunctionService` 暴露的
   `sortWorkspace` AppFunction（类全名
   `com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions#sortWorkspace`）：
   - 按传入的 `mode` 排序桌面（工作区）上的图标并重新铺到各屏网格上；
3. 汇总结果，形成可读的中文输出。

## 功能与参数

### 1. 排序桌面图标（sortWorkspace）

| 参数 | 必填 | 取值 |
| --- | --- | --- |
| `mode` | 是 | `NAME`（按名称，不区分大小写字母序）/ `TYPE`（按类型：应用 → 快捷方式 → 文件夹 → 小部件，组内按名称）/ `TIME`（按安装时间，最新安装在前，时间未知的排最后） |

排序只作用于桌面（工作区）图标，Dock / 热座（Hotseat）保持不变；图标会按左上→右下的
顺序重新整齐铺回各屏网格，尊重小部件的跨格占位。分发器对 `mode` 做了归一化（大小写与
中文说法均可，如 `按名称` / `time` 都能被识别）。

功能定义见 Launcher3 的
`packages/apps/Launcher3/modules/appfunctions/.../workspace/WorkspaceAppFunctions.kt`
（排序逻辑在 `WorkspaceSorter.kt`，参考其在多屏之间的重排实现）。

### 等效的 cmd 用法（app_function 命令行直调）

也可以通过 `app_function` 命令直接调用，效果与本 Skill 一致（函数标识符为 KSP 生成的
「类全名#函数名」完整 ID，与 AppFunctionCatalog 中的 id 一致）：

```shell
# 按名称排序桌面图标
cmd app_function execute-app-function \
  --brief-yaml \
  --package com.android.launcher3 \
  --function 'com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions#sortWorkspace' \
  --parameters '{"params":{"sortBy":{"mode":"NAME"}}}'

# 按类型整理桌面图标
cmd app_function execute-app-function \
  --brief-yaml \
  --package com.android.launcher3 \
  --function 'com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions#sortWorkspace' \
  --parameters '{"params":{"sortBy":{"mode":"TYPE"}}}'

# 按安装时间排序（最新在前）
cmd app_function execute-app-function \
  --brief-yaml \
  --package com.android.launcher3 \
  --function 'com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions#sortWorkspace' \
  --parameters '{"params":{"sortBy":{"mode":"TIME"}}}'
```

## 行为约束

- `mode` 必填，取值限定为 `NAME` / `TYPE` / `TIME`（分发器会做大小写与中文归一化）；其它
  取值 Launcher3 侧会返回失败（`success=false, errorCode=INVALID_PARAMETERS`），分发层会
  识别为失败并提示。
- 排序是「重排 + 重铺」：桌面图标整体按所选方式排序后重新均匀铺回各屏（行优先），Dock
  图标位置不动。
- 每个 AppFunction 步骤都会先经过 `PermissionGuard`，缺少权限时该节点标记为失败，
  并把具体原因返回给用户（而不是继续执行）。
- 本 Skill 只负责给桌面图标排序，不做添加 / 删除 / 移动图标的操作；文件类操作请使用
  file_op / file_delete Skill。
