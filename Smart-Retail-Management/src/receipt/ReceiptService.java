package receipt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public class ReceiptService {

    public void printReceipt(Receipt receipt) {

        validateReceipt(receipt);

        System.out.print(receipt.formatReceipt());
    }

    public void exportReceipt(Receipt receipt, Path file)
            throws IOException {

        validateReceipt(receipt);

        if (file == null) {
            throw new IllegalArgumentException(
                    "Export file path is required");
        }

        Files.writeString(
                file,
                receipt.formatReceipt(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
        );
    }

    private void validateReceipt(Receipt receipt) {

        if (receipt == null) {
            throw new IllegalArgumentException(
                    "Receipt is required");
        }
    }
}