import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 为本地冒烟生成 bcrypt 哈希（一次性脚本）。
 * 用法：java -cp <spring-security-crypto.jar> SmokeTokenGen <password>
 */
public class SmokeTokenGen {
    public static void main(String[] args) {
        if (args.length < 1) {
            System.out.println("usage: SmokeTokenGen <password>");
            return;
        }
        System.out.println(new BCryptPasswordEncoder().encode(args[0]));
    }
}
