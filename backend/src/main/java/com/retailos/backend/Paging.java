package com.retailos.backend;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
final class Paging {
    private Paging() {}
    static void validate(int page, int size) {
        if (page < 0 || size < 1 || size > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page must be nonnegative and size must be between 1 and 100");
    }
}
