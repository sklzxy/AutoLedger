package com.autoledger.data

import android.content.ContentValues
import android.content.Context

/** 默认商户关键词 -> 分类。命中即用，命中不了就是「其他」。 */
object DefaultRules {
    val LIST: List<Pair<String, String>> = listOf(
        // 餐饮
        "美团" to "餐饮", "饿了么" to "餐饮", "肯德基" to "餐饮", "麦当劳" to "餐饮",
        "星巴克" to "餐饮", "瑞幸" to "餐饮", "蜜雪" to "餐饮", "海底捞" to "餐饮",
        "喜茶" to "餐饮", "奈雪" to "餐饮", "华莱士" to "餐饮", "汉堡王" to "餐饮",
        "必胜客" to "餐饮", "茶百道" to "餐饮", "古茗" to "餐饮", "食堂" to "餐饮",
        "早餐" to "餐饮", "午餐" to "餐饮", "晚餐" to "餐饮", "外卖" to "餐饮",
        "饭店" to "餐饮", "餐厅" to "餐饮", "咖啡" to "餐饮", "奶茶" to "餐饮",

        // 交通
        "滴滴" to "交通", "高德" to "交通", "地铁" to "交通", "公交" to "交通",
        "12306" to "交通", "铁路" to "交通", "航空" to "交通", "航旅" to "交通",
        "加油" to "交通", "中石化" to "交通", "中石油" to "交通", "停车" to "交通",
        "出租车" to "交通", "哈啰" to "交通", "青桔" to "交通", "高速" to "交通",
        "ETC" to "交通", "充电桩" to "交通",

        // 购物
        "淘宝" to "购物", "天猫" to "购物", "京东" to "购物", "拼多多" to "购物",
        "唯品会" to "购物", "苏宁" to "购物", "抖音商城" to "购物", "超市" to "购物",
        "便利店" to "购物", "盒马" to "购物", "永辉" to "购物", "沃尔玛" to "购物",
        "山姆" to "购物", "小米" to "购物", "华为" to "购物", "苹果" to "购物",

        // 娱乐
        "腾讯视频" to "娱乐", "爱奇艺" to "娱乐", "优酷" to "娱乐", "芒果TV" to "娱乐",
        "网易云" to "娱乐", "QQ音乐" to "娱乐", "酷狗" to "娱乐", "哔哩哔哩" to "娱乐",
        "B站" to "娱乐", "Steam" to "娱乐", "游戏" to "娱乐", "电影" to "娱乐",
        "影城" to "娱乐", "KTV" to "娱乐", "健身" to "娱乐", "会员" to "娱乐",

        // 生活缴费
        "话费" to "生活缴费", "中国移动" to "生活缴费", "中国联通" to "生活缴费",
        "中国电信" to "生活缴费", "水费" to "生活缴费", "电费" to "生活缴费",
        "燃气" to "生活缴费", "物业" to "生活缴费", "宽带" to "生活缴费",
        "国家电网" to "生活缴费", "自来水" to "生活缴费",

        // 医疗
        "医院" to "医疗", "药店" to "医疗", "药房" to "医疗", "诊所" to "医疗",
        "体检" to "医疗", "口腔" to "医疗", "医疗" to "医疗",

        // 学习
        "书店" to "学习", "当当" to "学习", "课程" to "学习", "教育" to "学习",
        "培训" to "学习", "考试" to "学习", "学费" to "学习", "文具" to "学习",

        // 住房
        "房租" to "住房", "租金" to "住房", "公寓" to "住房", "中介" to "住房",
        "保洁" to "住房", "家政" to "住房",

        // 转账 / 红包 / 还款
        "转账" to "转账", "红包" to "红包", "还款" to "信用卡还款",
        "信用卡" to "信用卡还款", "花呗" to "信用卡还款", "白条" to "信用卡还款",
        "借呗" to "信用卡还款", "京东金条" to "信用卡还款"
    )
}

object RuleStore {

    fun all(ctx: Context): List<Rule> {
        val out = ArrayList<Rule>()
        LedgerDb.get(ctx).readableDatabase.rawQuery(
            "SELECT id, keyword, category FROM rules ORDER BY priority DESC, id ASC", null
        ).use { c ->
            while (c.moveToNext()) out.add(Rule(c.getLong(0), c.getString(1), c.getString(2)))
        }
        return out
    }

    /** 商户名命中第一条规则则返回分类 */
    fun match(ctx: Context, merchant: String): String? {
        if (merchant.isBlank()) return null
        val m = merchant.lowercase()
        LedgerDb.get(ctx).readableDatabase.rawQuery(
            "SELECT keyword, category FROM rules ORDER BY priority DESC, id ASC", null
        ).use { c ->
            while (c.moveToNext()) {
                val kw = c.getString(0)
                if (kw.isBlank()) continue
                if (m.contains(kw.lowercase())) return c.getString(1)
            }
        }
        return null
    }

    fun add(ctx: Context, keyword: String, category: String) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        val v = ContentValues()
        v.put("keyword", kw)
        v.put("category", category)
        v.put("priority", 10)
        LedgerDb.get(ctx).writableDatabase.insert("rules", null, v)
    }

    fun delete(ctx: Context, id: Long) {
        LedgerDb.get(ctx).writableDatabase.delete("rules", "id = ?", arrayOf(id.toString()))
    }
}
