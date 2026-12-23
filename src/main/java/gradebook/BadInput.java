package gradebook;

/** Something the teacher typed can't be used. The message is shown to them. */
public class BadInput extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public BadInput(String message) {
        super(message);
    }
}
