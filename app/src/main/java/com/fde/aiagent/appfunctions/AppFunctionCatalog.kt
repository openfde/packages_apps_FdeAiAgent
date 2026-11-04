package com.fde.aiagent.appfunctions

import com.fde.aiagent.R

/**
 * AppFunction 目录 —— 集中登记本智能体可以调用的所有 AppFunction。
 *
 * 目前有此能力：
 *  - 相册 `com.fde.gallery3d` 对外暴露的媒体能力（openImage / playVideo / editImage）；
 *  - 系统设置 `com.android.settings` 对外暴露的「设置控制 / 应用启动」能力：
 *    openSettingsPage（打开设置页）、adjustBrightness（调节屏幕亮度）、
 *    adjustMediaVolume（调节媒体音量）、setDarkTheme（开启/关闭深色主题）、
 *    openApp（按包名/应用名打开应用）；
 *  - 文件管理器 `com.android.documentsui` 对外暴露的文件操作能力：deleteFile（删除移入
 *    回收站）、moveFiles（移动文件夹下的文件）、renameFolder（重命名）、emptyTrash（清空回收站）、
 *    findFiles（按过滤条件查找）、deleteFilesByName（按名称前缀/后缀删除）、
 *    deleteFilesByTime（按最后修改时间删除）、findLargeFiles（找大文件）、
 *    findUnusedFiles（找不常用文件）、deleteFiles（删除显式路径列表）；
 *  - FDE 精选应用商店 `com.fde.download`（FDECuratedApps，androidx.appfunctions-service
 *    自动注册 PlatformAppFunctionService）对外暴露的能力：getAvailableApps（列出精选应用及
 *    安装/更新状态）、downloadAndInstallApp（后台下载并静默安装精选应用，按 packageName 或
 *    curated appName 识别）。
 *
 * 新增能力时只需在这里加一条 [AppFunction]，Skill / AI 客户端 / 分发器无需改动。
 */
object AppFunctionCatalog {

    const val GALLERY_PACKAGE = "com.fde.gallery3d"
    const val GALLERY_SERVICE = "com.fde.gallery3d.appfunctions.MediaAppFunctionsService"

    const val SETTINGS_PACKAGE = "com.android.settings"
    const val SETTINGS_SERVICE =
        "com.android.settings.appfunctions.OpenSettingsPageAppFunctionService"

    const val DOCUMENTS_PACKAGE = "com.android.documentsui"
    const val DOCUMENTS_SERVICE =
        "com.android.documentsui.appfunctions.DocumentsUiAppFunctionService"

    // FDE 精选应用商店（FDECuratedApps）通过 androidx.appfunctions-service 的
    // PlatformAppFunctionService（AAR manifest 自动注册）对外暴露 AppFunction；
    // 函数标识符为 KSP 生成的「类全名#函数名」完整 ID。
    const val CURATED_APPS_PACKAGE = "com.fde.download"
    const val CURATED_APPS_SERVICE = "androidx.appfunctions.service.PlatformAppFunctionService"
    const val FUNC_GET_AVAILABLE_APPS =
        "com.fde.download.appfunctions.CuratedAppsAppFunctions#getAvailableApps"
    const val FUNC_DOWNLOAD_AND_INSTALL_APP =
        "com.fde.download.appfunctions.CuratedAppsAppFunctions#downloadAndInstallApp"

    // Launcher3（http://packages/apps/Launcher3/modules/appfunctions）通过其主工程的
    // PlatformAppFunctionService（androidx.appfunctions-service，见 Launcher3
    // AndroidManifest.xml 注册）对外暴露工作区（WorkspaceAppFunctions）能力。
    // 函数标识符为 KSP 生成的「类全名#函数名」完整 ID。
    const val LAUNCHER_PACKAGE = "com.android.launcher3"
    const val LAUNCHER_SERVICE = "androidx.appfunctions.service.PlatformAppFunctionService"
    const val FUNC_SORT_WORKSPACE =
        "com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions#sortWorkspace"

    const val FUNC_OPEN_IMAGE = "openImage"
    const val FUNC_PLAY_VIDEO = "playVideo"
    const val FUNC_EDIT_IMAGE = "editImage"
    const val FUNC_OPEN_SETTINGS_PAGE = "openSettingsPage"
    const val FUNC_ADJUST_BRIGHTNESS = "adjustBrightness"
    const val FUNC_ADJUST_MEDIA_VOLUME = "adjustMediaVolume"
    const val FUNC_SET_DARK_THEME = "setDarkTheme"
    const val FUNC_OPEN_APP = "openApp"
    const val FUNC_DELETE_FILE = "deleteFile"
    const val FUNC_MOVE_FILES = "moveFiles"
    const val FUNC_RENAME_FOLDER = "renameFolder"
    const val FUNC_EMPTY_TRASH = "emptyTrash"
    const val FUNC_FIND_FILES = "findFiles"
    const val FUNC_DELETE_FILES_BY_NAME = "deleteFilesByName"
    const val FUNC_DELETE_FILES_BY_TIME = "deleteFilesByTime"
    const val FUNC_FIND_LARGE_FILES = "findLargeFiles"
    const val FUNC_FIND_UNUSED_FILES = "findUnusedFiles"
    const val FUNC_DELETE_FILES = "deleteFiles"

    /** 在相册中打开指定绝对路径的图片预览。 */
    val OPEN_IMAGE = AppFunction(
        id = FUNC_OPEN_IMAGE,
        packageName = GALLERY_PACKAGE,
        serviceName = GALLERY_SERVICE,
        description = "在相册应用(com.fde.gallery3d)中打开指定绝对路径的图片预览",
        descRes = R.string.appfunc_desc_open_image,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "图片的绝对路径，例如 /mnt/sdcard/Pictures/aa.png" },
                "title": { "type": "string", "description": "图片显示标题，例如 aa" }
              },
              "required": ["path", "title"]
            }
        """.trimIndent(),
        requiredParams = listOf("path", "title"),
    )

    /** 在相册中播放指定绝对路径的视频。 */
    val PLAY_VIDEO = AppFunction(
        id = FUNC_PLAY_VIDEO,
        packageName = GALLERY_PACKAGE,
        serviceName = GALLERY_SERVICE,
        description = "在相册应用(com.fde.gallery3d)中播放指定绝对路径的视频",
        descRes = R.string.appfunc_desc_play_video,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "视频的绝对路径，例如 /mnt/sdcard/Movies/clip.mp4" },
                "title": { "type": "string", "description": "视频显示标题" }
              },
              "required": ["path", "title"]
            }
        """.trimIndent(),
        requiredParams = listOf("path", "title"),
    )

    /**
     * 给指定图片添加滤镜并另存（path 必填；filter 可选、缺省 black_white 黑白、origin 表示
     * 不处理仅另存副本；outputPath 可选、缺省写入 Pictures/fde 目录）。功能定义见 FdeGallery
     * 的 assets/appfunctions.xml 与 MediaAppFunctionsService.editImage。
     */
    val EDIT_IMAGE = AppFunction(
        id = FUNC_EDIT_IMAGE,
        packageName = GALLERY_PACKAGE,
        serviceName = GALLERY_SERVICE,
        description = "给指定图片添加滤镜并保存（filter 可选，如 black_white 黑白；outputPath 可指定输出路径）",
        descRes = R.string.appfunc_desc_edit_image,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "源图片的绝对路径，例如 /sdcard/Download/bella.jpg" },
                "filter": { "type": "string", "description": "滤镜名称：black_white / bw（黑白）、sepia（怀旧）、retro（复古）、classic（经典）、soft（软化）、shine（发光）、mosaic（马赛克）、origin（仅另存副本）等，缺省 black_white" },
                "outputPath": { "type": "string", "description": "输出文件路径（PNG），缺省写入 Pictures/fde 目录" }
              },
              "required": ["path"]
            }
        """.trimIndent(),
        requiredParams = listOf("path"),
    )

    /** 打开指定的系统设置页面（参数 page，取值与 Settings 的 OpenSettingsPageAppFunctionService 一致）。 */
    val OPEN_SETTINGS_PAGE = AppFunction(
        id = FUNC_OPEN_SETTINGS_PAGE,
        packageName = SETTINGS_PACKAGE,
        serviceName = SETTINGS_SERVICE,
        description = "打开指定的系统设置页面（page 可选 wifi / display / sound / apps / storage）",
        descRes = R.string.appfunc_desc_open_settings_page,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "page": { "type": "string", "description": "要打开的系统设置页 key：wifi / display / sound / apps / storage" }
              },
              "required": ["page"]
            }
        """.trimIndent(),
        requiredParams = listOf("page"),
    )

    /**
     * 调节屏幕亮度（参数 action：brighten 调亮 / dim 调暗；step 每次调节的亮度百分比，
     * 可选、默认 10、范围 1~100，settings 侧通过 getPropertyLongArray 读取，因此分发时
     * step 会用 Long 属性下发）。功能定义见 Settings 的 fdesettings_appfunctions.xml 与
     * OpenSettingsPageAppFunctionService.adjustBrightness。
     */
    val ADJUST_BRIGHTNESS = AppFunction(
        id = FUNC_ADJUST_BRIGHTNESS,
        packageName = SETTINGS_PACKAGE,
        serviceName = SETTINGS_SERVICE,
        description = "调节屏幕亮度（action: brighten 调亮 / dim 调暗；step 可选，每次调节的亮度百分比）",
        descRes = R.string.appfunc_desc_adjust_brightness,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "action": { "type": "string", "description": "亮度调节方向：brighten（调亮）/ dim（调暗）" },
                "step": { "type": "integer", "description": "每次调节的亮度百分比，默认 10，范围 1~100" }
              },
              "required": ["action"]
            }
        """.trimIndent(),
        requiredParams = listOf("action"),
    )

    /**
     * 调节媒体音量 / 静音（参数 action：volume_up 调高 / volume_down 调低 / mute 静音 /
     * unmute 取消静音；step 每次调节的音量百分比，可选、仅 volume_up/volume_down 生效，默认 10、
     * 范围 1~100，映射到媒体音量的分档范围 [min, max]，settings 侧通过 getPropertyLongArray
     * 读取 step，因此分发时 step 用 Long 属性下发，通过 AudioManager#setStreamVolume 写回；
     * mute/unmute 通过 adjustStreamVolume 的 ADJUST_MUTE / ADJUST_UNMUTE 切换，幂等无副作用）。
     * 返回结果带 before / after 百分比与 muted 静音状态。
     * 功能定义见 Settings 的 fdesettings_appfunctions.xml 与
     * OpenSettingsPageAppFunctionService.adjustMediaVolume。
     */
    val ADJUST_MEDIA_VOLUME = AppFunction(
        id = FUNC_ADJUST_MEDIA_VOLUME,
        packageName = SETTINGS_PACKAGE,
        serviceName = SETTINGS_SERVICE,
        description = "调节媒体音量或静音（action: volume_up 调高 / volume_down 调低 / mute 静音 / unmute 取消静音；step 可选，仅 volume_up/volume_down 生效、每次调节的音量百分比）",
        descRes = R.string.appfunc_desc_adjust_media_volume,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "action": { "type": "string", "description": "音量操作：volume_up（调高）/ volume_down（调低）/ mute（静音）/ unmute（取消静音）" },
                "step": { "type": "integer", "description": "每次调节的音量百分比，仅 volume_up/volume_down 生效，默认 10，范围 1~100" }
              },
              "required": ["action"]
            }
        """.trimIndent(),
        requiredParams = listOf("action"),
    )

    /**
     * 开启 / 关闭深色主题（参数 action：on 开启 / off 关闭），通过
     * UiModeManager#setNightModeActivated(boolean) 切换，行为与
     * DarkModeActivationPreferenceController 一致。返回结果带 action / enabled。
     * 功能定义见 Settings 的 fdesettings_appfunctions.xml 与
     * OpenSettingsPageAppFunctionService.setDarkTheme。
     */
    val SET_DARK_THEME = AppFunction(
        id = FUNC_SET_DARK_THEME,
        packageName = SETTINGS_PACKAGE,
        serviceName = SETTINGS_SERVICE,
        description = "开启/关闭深色主题（action: on 开启深色模式 / off 关闭深色模式）",
        descRes = R.string.appfunc_desc_set_dark_theme,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "action": { "type": "string", "description": "深色主题开关：on（开启）/ off（关闭）" }
              },
              "required": ["action"]
            }
        """.trimIndent(),
        requiredParams = listOf("action"),
    )

    /**
     * 按包名或应用名打开某个应用（packageName 或 appName 至少提供一个，同时提供时以 packageName
     * 优先）：packageName 直接 getLaunchIntentForPackage；appName 对所有可启动应用做忽略大小写的
     * 精确 / 包含匹配，命中唯一应用后启动。成功后返回结果带解析出的 packageName / appName。
     * 功能定义见 Settings 的 fdesettings_appfunctions.xml 与
     * OpenSettingsPageAppFunctionService.openApp。
     */
    val OPEN_APP = AppFunction(
        id = FUNC_OPEN_APP,
        packageName = SETTINGS_PACKAGE,
        serviceName = SETTINGS_SERVICE,
        description = "按包名或应用名打开某个应用（packageName 或 appName，至少提供一个，同时提供时以 packageName 优先）",
        descRes = R.string.appfunc_desc_open_app,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "packageName": { "type": "string", "description": "要打开应用的包名，例如 com.android.settings" },
                "appName": { "type": "string", "description": "要打开应用的名称（label），例如“设置”或“相册”，按应用名匹配" }
              },
              "required": []
            }
        """.trimIndent(),
        requiredParams = listOf(),
    )

    /**
     * 删除（移入系统回收站）某个文件或文件夹（参数 path 必填：绝对路径或相对桌面的名称如
     * a.txt，等价于 /storage/emulated/0/Desktop/a.txt）。删除后可在回收站页面恢复，与
     * DocumentsUI「删除即移入回收站」行为一致，通过 FileUtils.trashPathSync 实现。
     * 结果带 status="ok" 与删除的文件路径 path。
     * 功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.deleteFile。
     */
    val DELETE_FILE = AppFunction(
        id = FUNC_DELETE_FILE,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "删除文件/文件夹（移入系统回收站，可恢复；path 必填，支持绝对路径或相对桌面的名称）",
        descRes = R.string.appfunc_desc_delete_file,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "要删除（移入回收站）的文件/文件夹路径，绝对路径或相对桌面名称，例如 /storage/emulated/0/Desktop/a.txt 或 a.txt" }
              },
              "required": ["path"]
            }
        """.trimIndent(),
        requiredParams = listOf("path"),
    )

    /**
     * 把某个文件夹下的所有文件/子文件夹移动到某个目标目录（参数 sourcePath 必填、源文件夹；
     * destinationPath 必填、目标目录）。目标目录不存在时自动创建；目标里已有同名项时自动生成
     * 唯一名称避免覆盖；返回实际移动的项数 movedCount。功能定义见 DocumentsUI 的
     * assets/appfunctions.xml 与 DocumentsUiAppFunctionService.moveFiles。
     */
    val MOVE_FILES = AppFunction(
        id = FUNC_MOVE_FILES,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "把源文件夹下的所有文件/子文件夹移动到目标目录（sourcePath 与 destinationPath 必填，支持绝对路径或相对桌面的名称）",
        descRes = R.string.appfunc_desc_move_files,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "sourcePath": { "type": "string", "description": "源文件夹路径（绝对路径或相对桌面的名称）" },
                "destinationPath": { "type": "string", "description": "目标目录路径（绝对路径或相对桌面的名称），不存在时自动创建" }
              },
              "required": ["sourcePath", "destinationPath"]
            }
        """.trimIndent(),
        requiredParams = listOf("sourcePath", "destinationPath"),
    )

    /**
     * 重命名某个文件/文件夹（参数 path 必填；newName 必填、新名称，不能含路径分隔符；目标位置
     * 已存在同名项则报错）。成功返回新路径 newPath。功能定义见 DocumentsUI 的
     * assets/appfunctions.xml 与 DocumentsUiAppFunctionService.renameFolder。
     */
    val RENAME_FOLDER = AppFunction(
        id = FUNC_RENAME_FOLDER,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "重命名文件/文件夹（path 与 newName 必填，支持绝对路径或相对桌面的名称）",
        descRes = R.string.appfunc_desc_rename_folder,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "要重命名的文件/文件夹路径（绝对路径或相对桌面的名称）" },
                "newName": { "type": "string", "description": "重命名后的新名称，例如 b.txt，不能含路径分隔符" }
              },
              "required": ["path", "newName"]
            }
        """.trimIndent(),
        requiredParams = listOf("path", "newName"),
    )

    /**
     * 清空系统回收站，永久删除回收站中的全部内容（实现参考
     * EmptyTrashActivity.emptyTrashAndFinish，通过 FileUtils.clearTrashFolder 删除并重置
     * trash_storage 标记）。无参数。返回实际删除项数 deletedCount。
     * 功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.emptyTrash。
     */
    val EMPTY_TRASH = AppFunction(
        id = FUNC_EMPTY_TRASH,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "清空系统回收站，永久删除回收站中的全部内容（无需参数，此操作不可恢复）",
        descRes = R.string.appfunc_desc_empty_trash,
        schemaJson = """
            {
              "type": "object",
              "properties": {},
              "required": []
            }
        """.trimIndent(),
        requiredParams = listOf(),
    )

    /**
     * 按过滤条件查找文件夹下的文件（只读）。参数 folder 必填，扫描其**直接子项**：
     * namePrefix / nameSuffix 按名称过滤，lastMonths（最近 N 个月修改）与 beforeDate / afterDate
     * （修改时间早于/晚于某个时间点，支持 yyyy-MM-dd / yyyy-MM-dd HH:mm:ss / epoch 毫秒）按时间
     * 过滤，limit 限制返回条数（按修改时间倒序）。返回 count / matches（路径列表）。
     * 功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.findFiles。
     */
    val FIND_FILES = AppFunction(
        id = FUNC_FIND_FILES,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "按名称/修改时间等过滤条件在文件夹下查找文件（只读，直接子项；findFiles）",
        descRes = R.string.appfunc_desc_find_files,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "folder": { "type": "string", "description": "要查找的文件夹路径（绝对路径或相对桌面的名称），扫描其直接子项" },
                "namePrefix": { "type": "string", "description": "名称前缀，仅返回名称以该前缀开头的子项" },
                "nameSuffix": { "type": "string", "description": "名称后缀，仅返回名称以该后缀结尾的子项" },
                "lastMonths": { "type": "integer", "description": "最近 N 个月内有修改的子项" },
                "beforeDate": { "type": "string", "description": "修改时间早于该时间点（yyyy-MM-dd / yyyy-MM-dd HH:mm:ss / epoch 毫秒）" },
                "afterDate": { "type": "string", "description": "修改时间晚于该时间点（yyyy-MM-dd / yyyy-MM-dd HH:mm:ss / epoch 毫秒）" },
                "limit": { "type": "integer", "description": "最多返回条数" }
              },
              "required": ["folder"]
            }
        """.trimIndent(),
        requiredParams = listOf("folder"),
    )

    /**
     * 删除某个文件夹下以指定前缀开头 / 后缀结尾的所有文件（prefix 与 suffix 至少提供一个，两个
     * 都提供时需同时满足）。recursive 可选、缺省 true（递归子文件夹）；requireConfirmation 可选、
     * 缺省 true（删除前弹窗逐项确认），传 false 直接删除。返回 deletedCount 与（最多 200 条的）
     * paths。功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.deleteFilesByName。
     */
    val DELETE_FILES_BY_NAME = AppFunction(
        id = FUNC_DELETE_FILES_BY_NAME,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "删除文件夹下以指定前缀开头/后缀结尾的所有文件（移入回收站，可恢复；deleteFilesByName）",
        descRes = R.string.appfunc_desc_delete_files_by_name,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "要扫描删除的文件夹路径（绝对路径或相对桌面的名称）" },
                "prefix": { "type": "string", "description": "名称前缀，删除以该前缀开头的文件" },
                "suffix": { "type": "string", "description": "名称后缀，删除以该后缀结尾的文件" },
                "recursive": { "type": "string", "description": "是否递归子文件夹（true/false，缺省 true）" },
                "requireConfirmation": { "type": "string", "description": "是否删除前弹窗逐项确认（true/false，缺省 true；传 false 直接删除）" }
              },
              "required": ["path"]
            }
        """.trimIndent(),
        requiredParams = listOf("path"),
    )

    /**
     * 删除某个文件夹下最后修改时间在 before / after（Unix epoch 毫秒）之前/之后的文件
     * （before 与 after 至少提供一个，都提供时需同时满足）。recursive / requireConfirmation
     * 同 deleteFilesByName。返回 deletedCount。功能定义见 DocumentsUI 的 assets/appfunctions.xml
     * 与 DocumentsUiAppFunctionService.deleteFilesByTime。
     */
    val DELETE_FILES_BY_TIME = AppFunction(
        id = FUNC_DELETE_FILES_BY_TIME,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "删除文件夹下最后修改时间在指定时间点之前/之后的所有文件（移入回收站，可恢复；deleteFilesByTime）",
        descRes = R.string.appfunc_desc_delete_files_by_time,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "要扫描删除的文件夹路径（绝对路径或相对桌面的名称）" },
                "before": { "type": "integer", "description": "最后修改时间早于该时间戳（Unix epoch 毫秒）" },
                "after": { "type": "integer", "description": "最后修改时间晚于该时间戳（Unix epoch 毫秒）" },
                "recursive": { "type": "string", "description": "是否递归子文件夹（true/false，缺省 true）" },
                "requireConfirmation": { "type": "string", "description": "是否删除前弹窗逐项确认（true/false，缺省 true；传 false 直接删除）" }
              },
              "required": ["path"]
            }
        """.trimIndent(),
        requiredParams = listOf("path"),
    )

    /**
     * 递归找出某个文件夹下的大文件。minSize（字节，缺省 100MB）为最小文件大小门槛，
     * recursive 可选（缺省 true），按大小降序、最多返回 limit 个（缺省 50）。结果带
     * count（命中总数）/ paths / sizes / lastModified / lastAccessed。
     * 功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.findLargeFiles。
     */
    val FIND_LARGE_FILES = AppFunction(
        id = FUNC_FIND_LARGE_FILES,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "递归找出文件夹下的大文件（按大小降序返回；findLargeFiles）",
        descRes = R.string.appfunc_desc_find_large_files,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "要扫描的文件夹路径（绝对路径或相对桌面的名称）" },
                "minSize": { "type": "integer", "description": "最小文件大小（字节），缺省 104857600（100MB）" },
                "recursive": { "type": "string", "description": "是否递归子文件夹（true/false，缺省 true）" },
                "limit": { "type": "integer", "description": "最多返回条数，缺省 50" }
              },
              "required": ["path"]
            }
        """.trimIndent(),
        requiredParams = listOf("path"),
    )

    /**
     * 递归找出某个文件夹下不常用的文件。days（缺省 30）表示最后访问/修改时间早于 N 天前的文件，
     * 按最久未使用在前排序，最多返回 limit 个（缺省 50）。结果带 count / paths / lastModified /
     * lastAccessed。功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.findUnusedFiles。
     */
    val FIND_UNUSED_FILES = AppFunction(
        id = FUNC_FIND_UNUSED_FILES,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "递归找出 N 天未被访问/修改的不常用文件（最久未使用在前；findUnusedFiles）",
        descRes = R.string.appfunc_desc_find_unused_files,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "path": { "type": "string", "description": "要扫描的文件夹路径（绝对路径或相对桌面的名称）" },
                "days": { "type": "integer", "description": "多少天（N）内未访问/未修改视为不常用，缺省 30" },
                "limit": { "type": "integer", "description": "最多返回条数，缺省 50" }
              },
              "required": ["path"]
            }
        """.trimIndent(),
        requiredParams = listOf("path"),
    )

    /**
     * 删除显式列出的文件路径（通常是 findFiles / findLargeFiles / findUnusedFiles 的查找结果）。
     * 参数 paths 必填（本调用方以单个字符串路径下发；也支持 {path} 兼容），requireConfirmation
     * 可选、缺省 true（删除前弹窗逐项确认），传 false 直接删除。返回 deletedCount / paths。
     * 功能定义见 DocumentsUI 的 assets/appfunctions.xml 与
     * DocumentsUiAppFunctionService.deleteFiles。
     */
    val DELETE_FILES = AppFunction(
        id = FUNC_DELETE_FILES,
        packageName = DOCUMENTS_PACKAGE,
        serviceName = DOCUMENTS_SERVICE,
        description = "删除显式列出的文件路径（移入回收站，可恢复；deleteFiles）",
        descRes = R.string.appfunc_desc_delete_files,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "paths": { "type": "string", "description": "待删除的文件路径（绝对路径或相对桌面的名称）" },
                "requireConfirmation": { "type": "string", "description": "是否删除前弹窗逐项确认（true/false，缺省 true；传 false 直接删除）" }
              },
              "required": ["paths"]
            }
        """.trimIndent(),
        requiredParams = listOf("paths"),
    )

    /**
     * 列出 FDE 精选应用商店（com.fde.download，FDECuratedApps）当前精选的应用。无参数。
     * 返回结果带 `apps` 数组（每项含 name / packageName / version / installed /
     * updateAvailable），供调用方了解哪些应用可安装/可更新。功能定义见 FDECuratedApps 的
     * `src/com/fde/download/appfunctions/CuratedAppsAppFunctions.kt#getAvailableApps`
     * （androidx.appfunctions-service 注册的 PlatformAppFunctionService）。
     */
    val GET_AVAILABLE_APPS = AppFunction(
        id = FUNC_GET_AVAILABLE_APPS,
        packageName = CURATED_APPS_PACKAGE,
        serviceName = CURATED_APPS_SERVICE,
        description = "列出 FDE 精选应用商店的应用及各自的安装/更新状态（无参数）",
        descRes = R.string.appfunc_desc_get_available_apps,
        schemaJson = """
            {
              "type": "object",
              "properties": {},
              "required": []
            }
        """.trimIndent(),
        requiredParams = listOf(),
    )

    /**
     * 后台下载并静默安装 FDE 精选应用商店（com.fde.download，FDECuratedApps）中的某个精选应用。
     * 按 [packageName]（优先，如 com.tencent.mm）或其 curated [appName]（如 微信）其中一个识别；
     * 已安装在最新精选版本时是 no-op（status="already_installed"），否则立即提交后台下载 +
     * 静默安装（status="submitted"）并返回，安装完成后异步继续。提交失败会抛
     * AppFunctionInvalidArgumentException（分发层按失败处理）。功能定义见 FDECuratedApps 的
     * `src/com/fde/download/appfunctions/CuratedAppsAppFunctions.kt#downloadAndInstallApp`。
     */
    val DOWNLOAD_AND_INSTALL_APP = AppFunction(
        id = FUNC_DOWNLOAD_AND_INSTALL_APP,
        packageName = CURATED_APPS_PACKAGE,
        serviceName = CURATED_APPS_SERVICE,
        description = "后台下载并静默安装 FDE 精选应用商店中的应用（packageName 或 appName 至少一个，同时提供时以 packageName 优先）",
        descRes = R.string.appfunc_desc_download_and_install_app,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "packageName": { "type": "string", "description": "要安装的精选应用包名，例如 com.tencent.mm" },
                "appName": { "type": "string", "description": "要安装的精选应用显示名（curated appName），例如 微信" }
              },
              "required": []
            }
        """.trimIndent(),
        requiredParams = listOf(),
    )

    /**
     * 排序桌面图标（sortWorkspace，com.android.launcher3 工作区 AppFunction）。按所选排序方式
     * 重排桌面（工作区）上的图标并重新铺到各屏网格上，Dock（Hotseat）保持不变：
     *  - mode=NAME：按名称做不区分大小写的字母序；
     *  - mode=TYPE：按类型分组（应用 → 快捷方式 → 文件夹 → 小部件），组内按名称字母序；
     *  - mode=TIME：按安装时间倒序（最新安装在前），安装时间未知的排最后。
     * 功能定义见 Launcher3 的
     * `modules/appfunctions/.../workspace/WorkspaceAppFunctions.kt#sortWorkspace`。
     */
    val SORT_WORKSPACE = AppFunction(
        id = FUNC_SORT_WORKSPACE,
        packageName = LAUNCHER_PACKAGE,
        serviceName = LAUNCHER_SERVICE,
        description = "排序桌面图标（sortWorkspace，com.android.launcher3）：按名称（NAME）、类型（TYPE）或安装时间（TIME）排序桌面图标",
        descRes = R.string.appfunc_desc_sort_workspace,
        schemaJson = """
            {
              "type": "object",
              "properties": {
                "mode": { "type": "string", "description": "排序方式：NAME（按名称字母序）/ TYPE（按类型，应用→快捷方式→文件夹→小部件，组内按名称）/ TIME（按安装时间，最新在前），大小写不敏感" }
              },
              "required": ["mode"]
            }
        """.trimIndent(),
        requiredParams = listOf("mode"),
    )

    val ALL: List<AppFunction> = listOf(
        OPEN_IMAGE, PLAY_VIDEO, EDIT_IMAGE,
        OPEN_SETTINGS_PAGE, ADJUST_BRIGHTNESS,
        ADJUST_MEDIA_VOLUME, SET_DARK_THEME, OPEN_APP,
        DELETE_FILE, MOVE_FILES, RENAME_FOLDER, EMPTY_TRASH,
        FIND_FILES, DELETE_FILES_BY_NAME, DELETE_FILES_BY_TIME,
        FIND_LARGE_FILES, FIND_UNUSED_FILES, DELETE_FILES,
        GET_AVAILABLE_APPS, DOWNLOAD_AND_INSTALL_APP,
        SORT_WORKSPACE,
    )

    private val byId: Map<String, AppFunction> = ALL.associateBy { it.id }

    fun get(id: String): AppFunction? = byId[id]
}
