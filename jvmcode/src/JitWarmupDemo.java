/**
 * JIT 预热观察：同一方法反复执行，测量随 JIT 编译带来的性能变化。
 * 用法（观察编译事件）：
 *   javac -encoding UTF-8 -d jvmcode/out jvmcode/src/JitWarmupDemo.java
 *   java -cp jvmcode/out -XX:+PrintCompilation JitWarmupDemo
 * 关闭分层编译对比：
 *   java -cp jvmcode/out -XX:-TieredCompilation -XX:+PrintCompilation JitWarmupDemo
 */
public class JitWarmupDemo {

    // 纯计算热点方法：循环次数足够多，易触发 OSR 与 C2 编译
    static long hotMethod(int iterations) {
        long sum = 0;
        for (int i = 0; i < iterations; i++) {
            sum += (i * 31L) ^ (i >>> 3);
        }
        return sum;
    }

    // 高频小方法：易被内联（inlining）
    static int add(int a, int b) { return a + b; }

    static long inlineHeavy(int n) {
        long s = 0;
        for (int i = 0; i < n; i++) s += add(i, i + 1);   // add() 通常被内联
        return s;
    }

    public static void main(String[] args) {
        System.out.println("JVM: " + System.getProperty("java.version"));
        System.out.println("每轮执行 hotMethod(20000)，共 12 轮，观察耗时随 JIT 编译的变化：\n");

        long checksum = 0;
        for (int round = 1; round <= 12; round++) {
            long t0 = System.nanoTime();
            checksum += hotMethod(20_000);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            System.out.println("  第" + (round < 10 ? " " : "") + round + " 轮: " + ms + " ms");
        }

        System.out.println("\n内联观察：inlineHeavy(5_000_000) 连续 3 次");
        for (int r = 1; r <= 3; r++) {
            long t0 = System.nanoTime();
            checksum += inlineHeavy(5_000_000);
            System.out.println("  第" + r + " 次: " + ((System.nanoTime() - t0) / 1_000_000) + " ms");
        }
        System.out.println("\nchecksum = " + checksum + "（防止 JIT 将结果优化掉）");
        System.out.println("提示：加 -XX:+PrintCompilation 可看到 hotMethod 的 % 行(OSR)与 3/4 级编译。");
    }
}
