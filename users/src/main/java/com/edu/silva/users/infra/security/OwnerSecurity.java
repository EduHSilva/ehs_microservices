package com.edu.silva.users.infra.security;

import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.repositories.CompanyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OwnerSecurity {

    private final CompanyRepository repository;

    public boolean isOwnerOrAdmin(UUID companyId) {

        Authentication auth = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (auth == null) {
            return false;
        }
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> Objects.equals(a.getAuthority(), "ROLE_ADMIN"));

        if (isAdmin) return true;

        Object principal = auth.getPrincipal();
        return repository.findById(companyId)
                .map(com.edu.silva.users.domain.entities.Company::getOwner)
                .map(owner -> owner != null && isSameUser(owner, principal, auth.getName()))
                .orElse(false);
    }

    private boolean isSameUser(User owner, Object principal, String authName) {
        if (principal instanceof User authenticated && authenticated.getId() != null && owner.getId() != null) {
            return owner.getId().equals(authenticated.getId());
        }
        return owner.getUsername() != null && owner.getUsername().equals(authName);
    }
}
