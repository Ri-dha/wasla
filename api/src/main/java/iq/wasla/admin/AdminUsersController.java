package iq.wasla.admin;

import java.util.Locale;
import java.util.UUID;

import iq.wasla.accounts.UserRole;
import iq.wasla.admin.AdminDtos.AdminUserRow;
import iq.wasla.admin.AdminDtos.RejectRequest;
import iq.wasla.admin.AdminDtos.UserPage;
import iq.wasla.admin.AdminUsersService.StatusFilter;
import iq.wasla.common.web.ApiException;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** FR-04: users and account review for admins. */
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
class AdminUsersController {

    private final AdminUsersService service;

    AdminUsersController(AdminUsersService service) {
        this.service = service;
    }

    @GetMapping
    UserPage list(@RequestParam(required = false) String text,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "" + AdminUsersService.DEFAULT_PAGE_SIZE) int pageSize) {
        return service.list(text, filter(UserRole.class, role, "role"), filter(StatusFilter.class, status, "status"),
                page, pageSize);
    }

    @GetMapping("/{id}")
    AdminUserRow get(@PathVariable String id) {
        return service.get(userId(id));
    }

    @PostMapping("/{id}/document/approve")
    AdminUserRow approve(@PathVariable String id) {
        return service.approve(userId(id));
    }

    @PostMapping("/{id}/document/reject")
    AdminUserRow reject(@PathVariable String id, @RequestBody(required = false) RejectRequest body) {
        return service.reject(userId(id), body == null ? null : body.note());
    }

    @PostMapping("/{id}/suspend")
    AdminUserRow suspend(@PathVariable String id) {
        return service.suspend(userId(id));
    }

    @PostMapping("/{id}/lift-suspension")
    AdminUserRow liftSuspension(@PathVariable String id) {
        return service.liftSuspension(userId(id));
    }

    private static UUID userId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "User not found");
        }
    }

    private static <E extends Enum<E>> E filter(Class<E> type, String value, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "Unknown " + name + " filter");
        }
    }
}
