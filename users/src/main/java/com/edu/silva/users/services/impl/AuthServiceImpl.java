package com.edu.silva.users.services.impl;

import com.edu.silva.users.infra.validation.CpfValidator;
import com.edu.silva.users.repositories.UserRepository;
import com.edu.silva.users.services.AuthService;
import org.jspecify.annotations.NonNull;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AuthServiceImpl implements AuthService {
    private final UserRepository userRepository;

    public AuthServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(@NonNull String username) throws UsernameNotFoundException {
        String identifier = username == null ? "" : username.trim();

        if (identifier.contains("@")) {
            UserDetails user = userRepository.findByEmail(identifier);
            if (user == null) {
                throw new UsernameNotFoundException("Usuário não encontrado com o e-mail: " + identifier);
            }
            return user;
        }

        String cpf = CpfValidator.normalize(identifier);
        if (!CpfValidator.isValid(cpf)) {
            throw new UsernameNotFoundException("Usuário não encontrado");
        }
        return userRepository.findByCpf(cpf)
                .map(user -> (UserDetails) user)
                .orElseThrow(() -> new UsernameNotFoundException("Usuário não encontrado"));
    }
}
