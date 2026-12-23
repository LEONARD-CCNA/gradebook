package gradebook;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** The sign-in and the grade bands, from application.yml or the environment. */
@ConfigurationProperties("gradebook")
public record Settings(String username, String password, List<Band> bands) {

    public record Band(String grade, BigDecimal from, String remark) {}

    public Settings {
        if (password == null || password.length() < 8) {
            throw new IllegalStateException("Set GRADEBOOK_PASSWORD to a password of 8 characters or more.");
        }
        if (bands == null || bands.isEmpty() || bands.getLast().from().signum() != 0) {
            throw new IllegalStateException("The last grade band has to start from 0, so that every mark has a grade.");
        }
        for (int i = 1; i < bands.size(); i++) {
            if (bands.get(i).from().compareTo(bands.get(i - 1).from()) >= 0) {
                throw new IllegalStateException("List the grade bands from the highest to the lowest.");
            }
        }
    }

    public Band band(BigDecimal percent) {
        return bands.stream().filter(b -> percent.compareTo(b.from()) >= 0).findFirst().orElseThrow();
    }
}
