package stirling.software.accounts.spaces;

import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.Space;
import stirling.software.accounts.core.SpaceFile;

/** Cleans text from users that other members will see. */
final class DisplayText {

    // Control characters, lone surrogates, line separators, and the direction overrides that make
    // "report-fdp.exe" read as "report-exe.pdf".
    private static final Pattern UNSAFE =
            Pattern.compile(
                    "[\\p{Cc}\\p{Cs}\\p{Zl}\\p{Zp}"
                            + "\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]");
    private static final Pattern ONLY_DOTS = Pattern.compile("[.\\s]*");

    private static final String UNNAMED = "unnamed";
    private static final int MAX_EXTENSION_LENGTH = 20;
    private static final int MAX_CONTENT_TYPE_LENGTH = 200;

    private DisplayText() {}

    static String spaceName(String raw) {
        String name = clean(raw);
        if (name.isEmpty() || name.length() > Space.MAX_NAME_LENGTH) {
            throw new AccountProblem(
                    HttpStatus.BAD_REQUEST,
                    "space_name_invalid",
                    "Give the space a name of up to " + Space.MAX_NAME_LENGTH + " characters.");
        }
        return name;
    }

    /** Never fails: a file whose name has nothing usable in it is still worth keeping. */
    static String fileName(String raw) {
        String name = clean(raw);
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1).strip();
        if (ONLY_DOTS.matcher(name).matches()) {
            return UNNAMED;
        }
        return shorten(name);
    }

    static String contentType(String raw) {
        try {
            MediaType type = MediaType.parseMediaType(raw == null ? "" : raw);
            String name = type.getType() + "/" + type.getSubtype();
            if (type.isConcrete() && name.length() <= MAX_CONTENT_TYPE_LENGTH) {
                return name;
            }
        } catch (InvalidMediaTypeException e) {
            // Handled like a type that is missing.
        }
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    private static String clean(String raw) {
        return raw == null ? "" : UNSAFE.matcher(raw).replaceAll("").strip();
    }

    private static String shorten(String name) {
        if (name.length() <= SpaceFile.MAX_NAME_LENGTH) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String extension =
                dot > 0 && name.length() - dot <= MAX_EXTENSION_LENGTH ? name.substring(dot) : "";
        int end = SpaceFile.MAX_NAME_LENGTH - extension.length();
        if (Character.isHighSurrogate(name.charAt(end - 1))) {
            end--;
        }
        return name.substring(0, end) + extension;
    }
}
