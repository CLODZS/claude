package com.clodzs.phone.test;

import com.clodzs.phone.apps.Shorts;
import com.clodzs.phone.core.*;
import com.clodzs.phone.web.Browser;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Runs the Shorts app against a local swipe feed, because the test machine cannot reach YouTube. */
public final class ShortsTest {
    static final String PAGE = """
        <meta name=viewport content="width=device-width"><style>html{scroll-snap-type:y mandatory}body{margin:0;background:#000}
        section{height:100vh;scroll-snap-align:start;scroll-snap-stop:always;position:relative}video{width:100%;height:100%}
        b{position:absolute;left:16px;bottom:30px;color:#fff;font:24px sans-serif}</style><body><script>
        window.taps=0;addEventListener('click',()=>taps++);
        for(let i=0;i<5;i++){const s=document.createElement('section'),v=document.createElement('video'),c=document.createElement('canvas');
        c.width=360;c.height=640;const g=c.getContext('2d');let t=0;setInterval(()=>{t++;g.fillStyle=`hsl(${i*70} 70% 45%)`;g.fillRect(0,0,360,640);
        g.fillStyle='#fff';g.fillRect(t*4%300,200+Math.sin(t/9)*80,60,60)},16);v.srcObject=c.captureStream(60);v.playsInline=true;v.muted=true;v.autoplay=true;
        s.append(v);s.insertAdjacentHTML('beforeend',`<b>Video ${i+1}</b>`);document.body.append(s)}
        addEventListener('scroll',()=>history.replaceState(0,'','#'+Math.round((document.scrollingElement.scrollTop||document.body.scrollTop)/innerHeight)),true)
        </script>""";

    static String eval(Browser b, String js) throws Exception {
        var q = new java.util.concurrent.SynchronousQueue<String>();
        b.eval(js, r -> new Thread(() -> { try { q.put(r); } catch (InterruptedException e) { } }).start());
        return q.poll(5, java.util.concurrent.TimeUnit.SECONDS);
    }

    public static void main(String[] a) throws Exception {
        Path out = Path.of(a[0]), dir = Files.createTempDirectory("shorts"), page = dir.resolve("feed.html");
        Files.createDirectories(out);
        Files.writeString(page, PAGE);
        System.setProperty("pocketphone.shortsUrl", page.toUri().toString());
        System.setProperty("pocketphone.browserArgs", "--no-sandbox");
        Phone phone = new Phone(new Snapshots.FakeHost(), dir);
        phone.store.data.browserPath = System.getProperty("browser");
        phone.setMode(Phone.Mode.OPEN);
        phone.start();
        phone.launch("shorts");
        Shorts app = (Shorts) phone.app("shorts");
        for (int i = 0; i < 150 && RunnerBot.get(app, "web") == null; i++) Thread.sleep(50);
        Browser web = (Browser) RunnerBot.get(app, "web");
        for (int i = 0; i < 300 && web.frame == null; i++) Thread.sleep(50);
        Snapshots.check(web.frame != null, "video picture arrives (" + web.state + " " + web.error + ")");
        Thread.sleep(1000);
        int before = web.frames;
        Thread.sleep(2000);
        System.out.println("frames per second: " + (web.frames - before) / 2 + ", size " + web.frame.getWidth() + "x" + web.frame.getHeight());
        Snapshots.check(eval(web, "'' + [...document.querySelectorAll('video')].every(v => !v.muted && Math.abs(v.volume - 0.6) < 0.02)").equals("true"), "volume is applied");
        phone.key(Keys.DOWN, false);
        Thread.sleep(1500);
        String hash = eval(web, "location.hash");
        Snapshots.check(hash.equals("#1"), "next goes one video down " + hash);
        phone.scroll(-1);
        Thread.sleep(1500);
        hash = eval(web, "location.hash");
        Snapshots.check(hash.equals("#2"), "mouse wheel goes one video down " + hash);
        ImageIO.write(web.frame, "png", out.resolve("shorts-frame.png").toFile());
        phone.key(Keys.UP, false);
        Thread.sleep(1500);
        hash = eval(web, "location.hash");
        Snapshots.check(hash.equals("#1"), "previous goes back up " + hash);
        phone.press(150, 300);
        phone.release(150, 300);
        Thread.sleep(400);
        Snapshots.check(eval(web, "'' + taps").equals("1"), "a click reaches the page");
        phone.setMode(Phone.Mode.HIDDEN);
        Thread.sleep(600);
        Snapshots.check(eval(web, "'' + [...document.querySelectorAll('video')].every(v => v.paused)").equals("true"), "closing the phone pauses the video");
        phone.setMode(Phone.Mode.HELD);
        Thread.sleep(600);
        Snapshots.check(eval(web, "'' + [...document.querySelectorAll('video')].some(v => !v.paused)").equals("true"), "holding the phone resumes it");
        Process p = (Process) RunnerBot.get(web, "process");
        phone.stop();
        Thread.sleep(1500);
        Snapshots.check(!p.isAlive(), "quitting closes the browser");
        System.exit(0);
    }
}
