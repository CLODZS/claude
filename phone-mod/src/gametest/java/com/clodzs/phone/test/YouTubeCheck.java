package com.clodzs.phone.test;

import com.clodzs.phone.apps.Shorts;
import com.clodzs.phone.core.*;
import com.clodzs.phone.web.Browser;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Opens the real Shorts site and reports what happens. Needs internet access to YouTube. */
public final class YouTubeCheck {
    public static void main(String[] a) throws Exception {
        Path out = Path.of(a[0]);
        Files.createDirectories(out);
        String proxy = System.getenv("HTTPS_PROXY");
        System.setProperty("pocketphone.browserArgs", "--no-sandbox" + (proxy == null ? "" : " --proxy-server=" + proxy));
        Phone phone = new Phone(new Snapshots.FakeHost(), Files.createTempDirectory("yt"));
        phone.store.data.browserPath = System.getProperty("browser");
        phone.setMode(Phone.Mode.OPEN);
        phone.start();
        phone.launch("shorts");
        Thread.sleep(12000);
        Browser web = (Browser) RunnerBot.get((Shorts) phone.app("shorts"), "web");
        for (int i = 0; i < 3; i++) {
            System.out.println("step " + i + ": " + web.state + " " + web.error + " url=" + ShortsTest.eval(web, "location.href") + " title=" + ShortsTest.eval(web, "document.title")
                + " videos=" + ShortsTest.eval(web, "JSON.stringify([...document.querySelectorAll('video')].map(v=>[v.paused,v.muted,v.volume,v.currentTime,v.readyState]))"));
            System.out.println("  failed hosts: " + ShortsTest.eval(web, "JSON.stringify([...new Set(performance.getEntriesByType('resource').filter(r=>r.responseStatus===0||r.transferSize===0).map(r=>new URL(r.name).host))])"));
            if (web.frame != null) ImageIO.write(web.frame, "png", out.resolve("yt" + i + ".png").toFile());
            phone.key(Keys.DOWN, false);
            Thread.sleep(4000);
        }
        phone.stop();
        System.exit(0);
    }
}
