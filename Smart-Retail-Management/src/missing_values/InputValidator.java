
package missing_values;

import java.util.Scanner;
import java.util.Locale;

public class InputValidator {

    private static final Scanner input = new Scanner(System.in);

    public static String readLine(String prompt) {

        System.out.print(prompt);

        return input.nextLine();
    }

    public static String readAgain(InputType type) {

        return readLine("Enter " + type + " again: ");
    }

    public static String check(InputType type, String content) {

        while (true) {

            try {

                if (content == null || content.trim().isEmpty()) {
                    throw new Missing_anything("Input is missing");
                }

                switch (type) {

                    case NAME:
                        if (!content.matches("[a-zA-Z ]+")) {
                            throw new Missing_anything("Invalid name");
                        }
                        break;

                    case NUMBER:
                        if (!content.matches("[0-9]+")) {
                            throw new Missing_anything("Invalid number");
                        }
                        break;

                    case ID:
                        if (!content.matches("[0-9]+")) {
                            throw new Missing_anything("Invalid ID");
                        }
                        break;

                    case PHONE:
                        if (!content.matches("01[0125][0-9]{8}")) {
                            throw new Missing_anything("Invalid phone");
                        }
                        break;

                    case EMAIL:
                        if (!content.matches(
                                "^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {

                            throw new Missing_anything("Invalid email");
                        }
                        break;

                    case CUSTOMER_ID:

                        content = content.strip();

                        if (!content.matches(
                                "(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {

                            throw new Missing_anything(
                                    "Invalid customer ID. Enter a UUID."
                            );
                        }

                        content = content.toLowerCase(Locale.ROOT);

                        break;
                }

                return content;

            } catch (Missing_anything e) {

                System.out.println("Incorrect Syntax");
                System.out.println(e.getMessage());

                content = InputValidator.readAgain(type);
            }
        }
    }
}
