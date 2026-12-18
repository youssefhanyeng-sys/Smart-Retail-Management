package persistence;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.*;
import java.util.EnumSet;
import java.util.List;

/** Restrict the empty file before any employee or credential data is written. */
final class PrivateFile {
    private PrivateFile() {}

    static void restrict(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class);
        if (posix != null) {
            posix.setPermissions(PosixFilePermissions.fromString("rw-------"));
            return;
        }
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        if (acl == null) throw new IOException("Employee storage requires file access controls");
        var owner = acl.getOwner();
        var entry = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build();
        acl.setAcl(List.of(entry));
        for (var permission : acl.getAcl()) {
            if (permission.type() == AclEntryType.ALLOW && !owner.equals(permission.principal()))
                throw new IOException("Cannot restrict employee file access to its owner");
        }
    }
}
