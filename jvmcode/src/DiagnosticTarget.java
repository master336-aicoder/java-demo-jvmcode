import java.util.concurrent.TimeUnit;

/**
 * 诊断靶场：常驻进程，内含多种典型线程状态，供 jps/jstack/jmap/jstat/jcmd 实操采样。
 * 用法：java -cp jvmcode/out -Xmx128m DiagnosticTarget [seconds]
 * 默认运行 60 秒后自动退出（受控，不会永久占用资源）。
 */
public class DiagnosticTarget {

    static final Object LOCK_A = new Object();
    static final Object LOCK_B = new Object();
    static volatile byte[] holder;   // volatile 防止分配被优化掉

    public static void main(String[] args) throws Exception {
        long seconds = args.length > 0 ? Long.parseLong(args[0]) : 60;
        System.out.println("DiagnosticTarget 启动，PID 可用 jps 查询；运行 " + seconds + " 秒后自动退出。");

        // 1. 正常休眠线程（TIMED_WAITING）
        Thread sleeper = new Thread(() -> sleepLoop(), "diag-sleeper");
        sleeper.setDaemon(true);
        sleeper.start();

        // 2. CPU 忙线程（RUNNABLE）
        Thread busy = new Thread(() -> {
            long x = 0;
            while (!Thread.currentThread().isInterrupted()) {
                x += Math.sqrt(x + 1);
                if ((x & 0xFFFFF) == 0) Thread.yield();
            }
        }, "diag-cpu-busy");
        busy.setDaemon(true);
        busy.start();

        // 3. 分配线程（制造 GC 活动）
        Thread allocator = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                holder = new byte[64 * 1024];
                try { TimeUnit.MILLISECONDS.sleep(2); } catch (InterruptedException e) { break; }
            }
        }, "diag-allocator");
        allocator.setDaemon(true);
        allocator.start();

        // 4. 死锁线程对（供 jstack -l 检测）
        deadlock("diag-deadlock-A", LOCK_A, LOCK_B);
        deadlock("diag-deadlock-B", LOCK_B, LOCK_A);

        System.out.println("已启动 5 类线程：sleeper / cpu-busy / allocator / deadlock-A / deadlock-B");
        System.out.println("建议采样命令：jps -l | jstack -l <pid> | jstat -gcutil <pid> 1000 5");
        System.out.println("             jcmd <pid> Thread.print | jcmd <pid> GC.class_histogram");
        System.out.flush();
        TimeUnit.SECONDS.sleep(seconds);
        System.out.println("DiagnosticTarget 运行结束，退出。");
    }

    static void deadlock(String name, Object first, Object second) {
        Thread t = new Thread(() -> {
            synchronized (first) {
                try { TimeUnit.MILLISECONDS.sleep(100); } catch (InterruptedException e) {}
                synchronized (second) {
                    System.out.println(name + " 拿到两把锁（本不该发生）");
                }
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    static void sleepLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try { TimeUnit.SECONDS.sleep(5); } catch (InterruptedException e) { break; }
        }
    }
}
