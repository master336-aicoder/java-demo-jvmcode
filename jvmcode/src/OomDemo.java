import java.util.ArrayList;
import java.util.List;

/**
 * OOM 复现：无限向 List 添加大对象，受 -Xmx 限制最终抛 OutOfMemoryError。
 * 用法（小堆快速复现，安全受控）：
 *   java -Xmx32m -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=jvmcode/dumps/ -cp jvmcode/out OomDemo
 * 堆转储文件较大，含敏感信息的风险：本例只存占位字节，生成的 dump 可安全删除。
 */
public class OomDemo {
    static final class Block {
        final byte[] data = new byte[1024 * 1024];   // 1MB
    }

    public static void main(String[] args) {
        List<Block> list = new ArrayList<>();
        int i = 0;
        try {
            while (true) {
                list.add(new Block());
                if (++i % 10 == 0) System.out.println("已分配 " + i + " 个 1MB Block");
            }
        } catch (OutOfMemoryError e) {
            System.out.println("\n=== 捕获 OOM ===");
            System.out.println("类型: " + e.getClass().getName());
            System.out.println("消息: " + e.getMessage());
            System.out.println("在分配第 " + (i + 1) + " 个 Block 时失败，list 中保留了 " + list.size() + " 个");
            System.out.println("排查路径：查看 hs_err / heap dump，用 MAT 的 Leak Suspects 找 GC Roots 引用链");
        }
    }
}
