package gradebook;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(Settings.class)
public class GradebookApplication {
    public static void main(String[] args) {
        SpringApplication.run(GradebookApplication.class, args);
    }
}
