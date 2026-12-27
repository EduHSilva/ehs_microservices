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

    /** CPF único entre usuários não excluídos (o {@code @SQLRestriction} vale na query derivada). */
    boolean existsByCpf(String cpf);

    /**
     * Busca o usuário pelo CPF (somente dígitos) entre contas não DELETED.
     * {@code @SQLRestriction} garante que o CPF de uma conta excluída não autentique.
     */
    Optional<User> findByCpf(String cpf);

    /**
     * Busca o dono do vínculo Google pelo claim {@code sub}, ignorando o soft delete
     * para que contas DELETED continuem bloqueadas e o índice único seja respeitado.
     */
    @Query(value = "select * from users where google_sub = :googleSub limit 1", nativeQuery = true)
    Optional<User> findAnyByGoogleSub(@Param("googleSub") String googleSub);

    long countByStatus(UserStatus status);

    long countByCompanyIsNull();

    /** Perfis ativos que possuem a role (ex.: listar personal e nutricionistas). */
    @Query("select distinct u from User u join u.roles r where r = :role and u.status = :status order by u.username asc")
    List<User> findByRoleAndStatus(@Param("role") UserRole role, @Param("status") UserStatus status);

    @Query("select u.createdDate from User u")
    List<Date> findAllCreatedDates();
}
