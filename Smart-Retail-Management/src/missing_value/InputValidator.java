package missing_value;
import java.util.Scanner;

public class InputValidator {

    private static final Scanner input = new Scanner(System.in);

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
                            if (!content.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
                                throw new Missing_anything("Invalid email");
                                }
                                    break;
                }

                return content;

            } catch (Missing_anything e) {

                System.out.println("Incorrect Syntax");
                System.out.println(e.getMessage());
                System.out.print("Enter " + type + " again: ");

                content = input.nextLine();
            }
        }
    }
}