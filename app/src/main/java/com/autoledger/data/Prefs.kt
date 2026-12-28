package com.autoledger.data

import android.content.Context

/** 轻量偏好：记住上次用的分类 / 账户 / 收支方向，以及主页外观设置 */
object Prefs {

    private fun sp(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    fun lastCategory(ctx: Context): String =
        sp(ctx).getString("last_category", "") ?: ""

    fun setLastCategory(ctx: Context, v: String) {
        sp(ctx).edit().putString("last_category", v).apply()
    }

    fun lastAccount(ctx: Context): String =
        sp(ctx).getString("last_account", "") ?: ""

    fun setLastAccount(ctx: Context, v: String) {
        sp(ctx).edit().putString("last_account", v).apply()
    }

    fun lastDirection(ctx: Context): Int = sp(ctx).getInt("last_direction", -1)

    fun setLastDirection(ctx: Context, v: Int) {
        sp(ctx).edit().putInt("last_direction", v).apply()
    }

    // ---------------- 外观：主页背景 ----------------

    fun bgEnabled(ctx: Context): Boolean = sp(ctx).getBoolean("bg_enabled", false)
    fun setBgEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("bg_enabled", v).apply()

    /** 自定义照片的绝对路径；空串表示只用渐变预设 */
    fun bgPath(ctx: Context): String = sp(ctx).getString("bg_path", "") ?: ""
    fun setBgPath(ctx: Context, v: String) = sp(ctx).edit().putString("bg_path", v).apply()

    /** 渐变预设序号；-1 表示不用预设 */
    fun bgPreset(ctx: Context): Int = sp(ctx).getInt("bg_preset", 0)
    fun setBgPreset(ctx: Context, v: Int) = sp(ctx).edit().putInt("bg_preset", v).apply()

    /** 压暗强度 0..80（百分比） */
    fun bgDim(ctx: Context): Int = sp(ctx).getInt("bg_dim", 30)
    fun setBgDim(ctx: Context, v: Int) = sp(ctx).edit().putInt("bg_dim", v).apply()

    /** 模糊半径 0..25（dp），Android 12 以下不生效 */
    fun bgBlur(ctx: Context): Int = sp(ctx).getInt("bg_blur", 0)
    fun setBgBlur(ctx: Context, v: Int) = sp(ctx).edit().putInt("bg_blur", v).apply()

    /** 0 = 铺满裁剪，1 = 完整显示 */
    fun bgFit(ctx: Context): Int = sp(ctx).getInt("bg_fit", 0)
    fun setBgFit(ctx: Context, v: Int) = sp(ctx).edit().putInt("bg_fit", v).apply()

    /** 照片平移：相对屏幕宽高的比例，0 表示居中 */
    fun bgOffsetX(ctx: Context): Float = sp(ctx).getFloat("bg_offset_x", 0f)
    fun setBgOffsetX(ctx: Context, v: Float) = sp(ctx).edit().putFloat("bg_offset_x", v).apply()
    fun bgOffsetY(ctx: Context): Float = sp(ctx).getFloat("bg_offset_y", 0f)
    fun setBgOffsetY(ctx: Context, v: Float) = sp(ctx).edit().putFloat("bg_offset_y", v).apply()

    /** 照片缩放：1 = 铺满，最大 4 倍 */
    fun bgPhotoScale(ctx: Context): Float = sp(ctx).getFloat("bg_photo_scale", 1f)
    fun setBgPhotoScale(ctx: Context, v: Float) = sp(ctx).edit().putFloat("bg_photo_scale", v).apply()

    /** 0 = 只首页，1 = 所有页面 */
    fun bgScope(ctx: Context): Int = sp(ctx).getInt("bg_scope", 1)
    fun setBgScope(ctx: Context, v: Int) = sp(ctx).edit().putInt("bg_scope", v).apply()

    /** 卡片是否用半透明（背景图下更通透） */
    fun bgTranslucentCards(ctx: Context): Boolean = sp(ctx).getBoolean("bg_translucent", true)
    fun setBgTranslucentCards(ctx: Context, v: Boolean) =
        sp(ctx).edit().putBoolean("bg_translucent", v).apply()
    /** 透明度：0 不透明，100 完全透明；迁移旧版半透明开关。 */
    fun bgCardTransparency(ctx: Context): Int = sp(ctx).getInt("bg_card_transparency", if (bgTranslucentCards(ctx)) 28 else 0).coerceIn(0, 100)
    fun setBgCardTransparency(ctx: Context, value: Int) = sp(ctx).edit().putInt("bg_card_transparency", value.coerceIn(0, 100)).apply()
    fun bgPhotoRevision(ctx: Context): Long = sp(ctx).getLong("bg_photo_revision", 0L)
    fun setBgPhotoRevision(ctx: Context, value: Long) = sp(ctx).edit().putLong("bg_photo_revision", value).apply()
    /** 原始相册文件及正向预览；与最终裁剪背景分开保存。 */
    fun bgSourcePath(ctx: Context): String = sp(ctx).getString("bg_source_path", "") ?: ""
    fun bgSourcePreview(ctx: Context): String = sp(ctx).getString("bg_source_preview", "") ?: ""
    fun bgCropLeft(ctx: Context): Float = sp(ctx).getFloat("bg_crop_left", -1f)
    fun bgCropTop(ctx: Context): Float = sp(ctx).getFloat("bg_crop_top", 0f)
    fun bgCropWidth(ctx: Context): Float = sp(ctx).getFloat("bg_crop_width", 1f)
    fun bgCropHeight(ctx: Context): Float = sp(ctx).getFloat("bg_crop_height", 1f)
    fun saveCroppedBackground(ctx: Context, path: String, source: String, preview: String,
        revision: Long, left: Float, top: Float, width: Float, height: Float) {
        val prefs = sp(ctx)
        val keys = listOf("bg_path", "bg_source_path", "bg_source_preview", "bg_photo_revision", "bg_enabled",
            "bg_crop_left", "bg_crop_top", "bg_crop_width", "bg_crop_height", "bg_offset_x", "bg_offset_y", "bg_photo_scale", "bg_fit")
        val before = prefs.all.filterKeys { it in keys }
        val committed = prefs.edit().putString("bg_path", path)
            .putString("bg_source_path", source).putString("bg_source_preview", preview)
            .putLong("bg_photo_revision", revision).putBoolean("bg_enabled", true)
            .putFloat("bg_crop_left", left).putFloat("bg_crop_top", top)
            .putFloat("bg_crop_width", width).putFloat("bg_crop_height", height)
            .putFloat("bg_offset_x", 0f).putFloat("bg_offset_y", 0f).putFloat("bg_photo_scale", 1f)
            .putInt("bg_fit", 0).commit()
        if (!committed) {
            // commit失败仍会更新SharedPreferences内存，先恢复旧引用再向界面报告失败。
            val restore = prefs.edit()
            keys.forEach { restore.remove(it) }
            before.forEach { (key,value) -> when(value) {
                is String -> restore.putString(key,value)
                is Int -> restore.putInt(key,value)
                is Float -> restore.putFloat(key,value)
                is Long -> restore.putLong(key,value)
                is Boolean -> restore.putBoolean(key,value)
            } }
            restore.commit()
            error("保存照片设置失败，旧背景保持不变")
        }
    }
    fun clearCropSource(ctx: Context) {
        sp(ctx).edit().remove("bg_source_path").remove("bg_source_preview").remove("bg_crop_left")
            .remove("bg_crop_top").remove("bg_crop_width").remove("bg_crop_height").apply()
    }
}
