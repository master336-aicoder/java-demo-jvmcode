import java.util.List;
import java.util.ArrayList;

/**
 * 字节码基础示例：展示会被 javap -c -v 反编译出典型字节码的各类语法结构。
 * 编译：javac -encoding UTF-8 -d jvmcode/out jvmcode/src/BytecodeDemo.java
 * 反编译：javap -c -p -v -classpath jvmcode/out BytecodeDemo
 */
public class BytecodeDemo {

    static final int CONST = 7;          // 常量 -> ldc / iconst

    /** 算术 + 局部变量：iload/istore/iadd/imul/ireturn */
    static int arithmetic(int a, int b) {
        int x = a + b;
        int y = x * CONST;
        return y - 3;
    }

    /** 分支与循环：if_icmpge / goto / iinc */
    static int sumLoop(int n) {
        int sum = 0;
        for (int i = 0; i <= n; i++) {
            sum += i;
        }
        return sum;
    }

    /** 对象创建与调用：new / dup / invokespecial / invokevirtual */
    static String makePerson(String name, int age) {
        Person p = new Person(name, age);
        return p.introduce();
    }

    /** 异常处理：try-catch 生成 Exception table，athrow */
    static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 泛型与增强 for：实际擦除为 List.iterator() + invokeinterface */
    static int sumList(List<Integer> nums) {
        int total = 0;
        for (Integer n : nums) total += n;   // 自动拆箱 intValue()
        return total;
    }

    /** Lambda + 字符串拼接：invokedynamic (LambdaMetafactory / StringConcatFactory) */
    static String lambdaAndConcat(int n) {
        java.util.function.IntUnaryOperator op = x -> x * 2;
        return "result=" + op.applyAsInt(n);
    }

    static class Person {
        private final String name;
        private final int age;
        Person(String name, int age) { this.name = name; this.age = age; }
        String introduce() { return name + ":" + age; }
    }

    public static void main(String[] args) {
        System.out.println("arithmetic(3,5) = " + arithmetic(3, 5));
        System.out.println("sumLoop(10)     = " + sumLoop(10));
        System.out.println("makePerson      = " + makePerson("Tom", 20));
        System.out.println("parseIntSafe    = " + parseIntSafe("abc"));
        List<Integer> nums = new ArrayList<>();
        nums.add(1); nums.add(2); nums.add(3);
        System.out.println("sumList         = " + sumList(nums));
        System.out.println("lambdaAndConcat = " + lambdaAndConcat(21));
        System.out.println("\n提示：运行 javap -c -p -v -classpath jvmcode/out BytecodeDemo 查看对应字节码。");
    }
}
