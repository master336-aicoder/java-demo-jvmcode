import java.util.concurrent.TimeUnit;

/**
 * 逃逸分析与标量替换：同一逻辑，对象"不逃逸"时可被 JIT 拆散为局部变量（消除堆分配）。
 *
 * 运行（默认开启逃逸分析 + 标量替换）：
 *   javac -encoding UTF-8 -d jvmcode/out jvmcode/src/EscapeAnalysisDemo.java
 *   java -Xmx64m -cp jvmcode/out EscapeAnalysisDemo
 * 关闭逃逸分析对比（对象真的分配在堆上，更容易触发 GC）：
 *   java -Xmx64m -XX:-DoEscapeAnalysis -cp jvmcode/out EscapeAnalysisDemo
 * 关闭标量替换对比：
 *   java -Xmx64m -XX:-EliminateAllocations -cp jvmcode/out EscapeAnalysisDemo
 */
public class EscapeAnalysisDemo {

    /** 只需要两个字段的小对象 */
    static final class Point {
        final int x;
        final int y;
        Point(int x, int y) { this.x = x; this.y = y; }
    }

    /** 不逃逸：Point 只在方法内使用，未返回、未存入共享结构 -> 可被标量替换 */
    static long noEscape(int n) {
        long sum = 0;
        for (int i = 0; i < n; i++) {
            Point p = new Point(i, i + 1);   // 看似每次分配一个对象
            sum += p.x + p.y;                // JIT 可优化为 sum += i + (i+1)
        }
        return sum;
    }

    /** 逃逸：对象存入静态数组，JIT 无法标量替换，必须真实分配 */
    static Point[] sink = new Point[1];
    static long escaping(int n) {
        long sum = 0;
        for (int i = 0; i < n; i++) {
            Point p = new Point(i, i + 1);
            sink[0] = p;                     // 逃逸：被写到方法外可见的位置
            sum += p.x + p.y;
        }
        return sum;
    }

    public static void main(String[] args) throws Exception {
        int n = 20_000_000;
        System.out.println("逃逸分析默认值检查：" );
        printFlag("DoEscapeAnalysis");
        printFlag("EliminateAllocations");
        System.out.println("\n每组循环 " + n + " 次，先预热再测量 3 轮（单位 ms）\n");

        // 预热，让 JIT 编译 two loops
        noEscape(2_000_000);
        escaping(2_000_000);

        for (int r = 1; r <= 3; r++) {
            long t0 = System.nanoTime();
            long a = noEscape(n);
            long msA = (System.nanoTime() - t0) / 1_000_000;

            t0 = System.nanoTime();
            long b = escaping(n);
            long msB = (System.nanoTime() - t0) / 1_000_000;

            System.out.println("  第" + r + "轮: 不逃逸(noEscape)=" + msA + " ms"
                    + " | 逃逸(escaping)=" + msB + " ms"
                    + " | 校验=" + (a == b ? "OK" : "FAIL"));
        }
        System.out.println("\n说明：开启逃逸分析时 noEscape 通常明显更快，因其堆分配被消除；");
        System.out.println("      用 -XX:-DoEscapeAnalysis 或 -XX:-EliminateAllocations 关闭后差距会缩小。");
    }

    static void printFlag(String name) {
        // 借助 VM flags 输出需要 -XX:+PrintFlagsFinal，这里只打印提示
        System.out.println("  可用 java -XX:+PrintFlagsFinal -version | grep " + name + " 查看");
    }
}
