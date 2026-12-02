package com.edu.silva.users.repositories;

import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.domain.enums.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;


public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
    @Query("select u from User u where lower(u.email) = lower(:email)")
    UserDetails findByEmail(@Param("email") String email);

    /**
     * Busca ignorando o {@code @SQLRestriction} de soft delete, para detectar
     * e-mails já usados (inclusive por usuários DELETED) sem criar duplicatas.
     */
    @Query(value = "select * from users where lower(email) = lower(:email) limit 1", nativeQuery = true)
    Optional<User> findAnyByEmail(@Param("email") String email);

    long countByStatus(UserStatus status);

    long countByCompanyIsNull();

    /** Perfis ativos que possuem a role (ex.: listar personal e nutricionistas). */
    @Query("select distinct u from User u join u.roles r where r = :role and u.status = :status order by u.username asc")
    List<User> findByRoleAndStatus(@Param("role") UserRole role, @Param("status") UserStatus status);

    @Query("select u.createdDate from User u")
    List<Date> findAllCreatedDates();
}
