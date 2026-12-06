package com.fielddruglogger.records;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Works out an image's type from its first bytes ("magic numbers"), not
 * from the file name or the Content-Type the browser claims, which anyone
 * can fake.
 */
final class ImageType {

    private ImageType() {
    }

    static String detect(byte[] b) {
        if (b == null || b.length < 12) {
            throw unsupported();
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        throw unsupported();
    }

    private static ResponseStatusException unsupported() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "The photo must be a JPEG, PNG or WebP image");
    }
}
