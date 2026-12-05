# 时序命名 (ChronoName)

面向 **Android 14+ (API 34+)**、重点适配 **小米 14 (HyperOS)** 的本地照片批量按原始拍摄时间重命名工具。

## 核心特性

1. **打开即看最近照片，不等全量加载**
   - 使用 `ContentResolver` SQL 原生分页 (`QUERY_ARG_LIMIT` / `QUERY_ARG_OFFSET`)，首屏仅加载最新 75 张并立即渲染；滚动到底部时无感增量加载，相册列表后台并发聚合。
   - **每行最多 5 张**（默认 4 张，设置中支持 3 / 4 / 5 张，硬上限 5 张）。
   - 左上角入口滑出左侧相册抽屉，展示相册封面、名称、照片数量，并清晰标记当前相册；切换相册后继续沿用设置中的「最近」或「按日期」浏览方式。
2. **流畅选图与预览**
   - **点按全屏预览**：深色画廊画布 + `HorizontalPager` 左右滑动 + 双击缩放 + 懒加载显示文件内原始拍摄时间，并可在预览页直接「选中此图」。
   - **长按进入多选 + 拖动连选**：支持长按任意照片进入多选并拖动经过多张照片连续选择（含顶部/底部边缘自动平滑滚动）。
   - **按日期一键选中当天**：按日期浏览时，每个日期分组右侧提供「选当天 / 已选当天」一键全选与反选。
3. **严格读取原始拍摄时间，绝不拿修改时间冒充**
   - 仅提取照片文件内的 `EXIF DateTimeOriginal` → `EXIF DateTimeDigitized` → `XMP exif:DateTimeOriginal / photoshop:DateCreated`（在 Android 14+ 优先通过 `MediaStore.setRequireOriginal` 读取原始未脱敏头信息）。
   - 严禁使用 `EXIF TAG_DATETIME`（修改时间）或文件系统/MediaStore `DATE_MODIFIED`。
   - 缺少原始拍摄时间或遇到同目录/同批次重名（忽略大小写）时**一律跳过**，绝不覆盖其他照片。
4. **设置记忆与无打扰流程**
   - 自定义日期格式（含常用预设与实时校验）、前缀、后缀。
   - 浏览方式（最近／按日期）和保存方式（直接重命名原文件／另存副本）在设置页通过 DataStore 持久化记住，**首页不重复放切换入口，执行时不重复询问**。
   - 执行前展示原文件名 → 新文件名及跳过原因；直接重命名模式仅在系统需要时通过 `MediaStore.createWriteRequest` 一次性申请批量授权。
   - 结果页按 **失败 → 跳过 → 成功** 排序，原因一目了然。
5. **范围与隐私边界**
   - 只改文件名（直接更新 `DISPLAY_NAME`，或另存副本时逐字节无损拷贝），不重压缩、不改动像素与原始拍摄时间。
   - 全程手机本地处理，**`AndroidManifest.xml` 不声明 `INTERNET` 权限**。

## 构建与测试

```bash
gradle testDebugUnitTest assembleDebug
```

Debug APK 输出路径：`app/build/outputs/apk/debug/app-debug.apk`
