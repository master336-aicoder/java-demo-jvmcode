import java.util.concurrent.TimeUnit;

/**
 * 频繁 Full GC 复现：小堆 + 持续分配 + 保留部分对象晋升老年代。
 * 用法：java -Xmx32m -Xmn8m -XX:+PrintGCDetails 不再支持(Java9+)，改用 -Xlog:gc*:file=...
 *   java -Xmx64m -Xms64m -Xmn16m -Xlog:gc -cp jvmcode/out FullGcDemo
 * 另开终端：jstat -gcutil <pid> 1000 10 观察 FGC/FGCT 增长。
 */
public class FullGcDemo {
    static java.util.List<byte[]> oldGenOccupancy = new java.util.ArrayList<>();

    public static void main(String[] args) throws Exception {
        System.out.println("FullGcDemo 启动，持续分配并保留 256KB 对象填满老年代，运行 15 秒。");
        int i = 0;
        long end = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < end) {
            byte[] tmp = new byte[512 * 1024];       // 短命大对象 -> 触发 young GC
            tmp[0] = 1;
            if (i % 3 == 0) {
                oldGenOccupancy.add(new byte[256 * 1024]);  // 1/3 晋升长期存活 -> 老年代增长 -> Full GC
            }
            i++;
            if (i % 100 == 0) System.out.println("  已循环 " + i + " 次，保留对象 " + oldGenOccupancy.size() + " 个");
            TimeUnit.MILLISECONDS.sleep(5);
        }
        System.out.println("FullGcDemo 结束，共保留 " + oldGenOccupancy.size() + " 个对象。");
    }
}
