package com.bonteh.dadtv;

import android.app.Application;

import com.bonteh.dadtv.yt.DownloaderImpl;

import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class App extends Application {
    /** 所有网络 / 解析工作都放在这里跑，不卡画面。 */
    public static final ExecutorService IO = Executors.newFixedThreadPool(3);

    @Override
    public void onCreate() {
        super.onCreate();
        NewPipe.init(DownloaderImpl.getInstance(),
                new Localization("zh", "TW"),
                new ContentCountry("MY"));
        IO.execute(() -> Catalog.load(this)); // 先读好，打开节目时就不用等
    }
}
