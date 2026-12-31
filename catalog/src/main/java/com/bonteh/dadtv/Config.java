package com.bonteh.dadtv;

import java.util.ArrayList;
import java.util.List;

/** App 里 Config.Show 的精简版（没有 Android）。key() 必须和 App 的一样。 */
public final class Config {
    public static final class Show {
        public String type;
        public String title;
        public String query;
        public String url;
        public List<String> must = new ArrayList<>();
        public List<String> exclude = new ArrayList<>();
        public int minMinutes;

        public String key() {
            return type + "|" + title + "|" + (url != null ? url : query);
        }
    }
}
