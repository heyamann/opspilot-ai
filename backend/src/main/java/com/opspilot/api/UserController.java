package com.opspilot.api;

import com.opspilot.api.dto.UserDtos;
import com.opspilot.security.CurrentUser;
import com.opspilot.service.UserService;
import com.opspilot.util.WebRequests;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
public class UserController {

    private final UserService userService;
    private final CurrentUser currentUser;

    public UserController(UserService userService, CurrentUser currentUser) {
        this.userService = userService;
        this.currentUser = currentUser;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserDtos.UserSummary> list() {
        return userService.listAll();
    }

    @GetMapping("/engineers")
    @PreAuthorize("hasAnyRole('ADMIN','ENGINEER')")
    public List<UserDtos.UserSummary> engineers() {
        return userService.assignableEngineers();
    }

    @PatchMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public UserDtos.UserSummary updateRole(
            @PathVariable Long id,
            @Valid @RequestBody UserDtos.UpdateRoleRequest request,
            HttpServletRequest httpRequest) {
        return userService.updateRole(currentUser.require(), id, request.role(), WebRequests.clientIp(httpRequest));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public UserDtos.UserSummary updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UserDtos.UpdateStatusRequest request,
            HttpServletRequest httpRequest) {
        return userService.updateStatus(currentUser.require(), id, request.active(), WebRequests.clientIp(httpRequest));
    }
}
