package com.bonteh.dadtv.yt;

/** 小工具：繁→简（只针对节目名常用字）与中文数字。 */
public final class Zh {
    private static final String TRAD =
            "濟來樂師開講經說張劇話傳歡聖嚴雲淨靜語愛場視頻臺華國寶獅龍門東陳鄭劉錄齊顛"
          + "釋觀與為們這個還過點時間後會對發長現實學應關麼裡無種當義兩數萬"
          + "報導戲電錢業聽讀寫書見覺親壽慶祿閣條識義誠願悅聲處禮懺彌陀佛號蓮淨"
          + "遊記濤齡醫訓紀剛壇廣網絡輯鍾齋傳孃俠鍋羅評聲廣播頻";
    private static final String SIMP =
            "济来乐师开讲经说张剧话传欢圣严云净静语爱场视频台华国宝狮龙门东陈郑刘录齐颠"
          + "释观与为们这个还过点时间后会对发长现实学应关么里无种当义两数万"
          + "报导戏电钱业听读写书见觉亲寿庆禄阁条识义诚愿悦声处礼忏弥陀佛号莲净"
          + "游记涛龄医训纪刚坛广网络辑钟斋传娘侠锅罗评声广播频";

    private Zh() { }

    public static String toSimplified(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int idx = TRAD.indexOf(c);
            sb.append(idx >= 0 && idx < SIMP.length() ? SIMP.charAt(idx) : c);
        }
        return sb.toString();
    }

    /** 一 ~ 九百九十九 */
    public static int chineseNumber(String s) {
        String digits = "零一二三四五六七八九";
        int total = 0;
        int current = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '〇') {
                c = '零';
            } else if (c == '两') {
                c = '二';
            }
            int d = digits.indexOf(c);
            if (d >= 0) {
                current = d;
            } else if (c == '十') {
                total += (current == 0 ? 1 : current) * 10;
                current = 0;
            } else if (c == '百') {
                total += (current == 0 ? 1 : current) * 100;
                current = 0;
            } else {
                return -1;
            }
        }
        return total + current;
    }
}
