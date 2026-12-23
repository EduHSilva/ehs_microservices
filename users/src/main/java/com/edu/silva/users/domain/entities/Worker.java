package com.edu.silva.users.domain.entities;

import com.edu.silva.users.domain.enums.WorkerStatus;
import com.edu.silva.users.domain.enums.WorkerType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.io.Serializable;
import java.util.Date;
import java.util.UUID;

@Data
@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "workers")
@SQLDelete(sql = "UPDATE workers SET status = 'DELETED' WHERE id=?")
@SQLRestriction("status <> 'DELETED'")
public class Worker implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @CreationTimestamp
    private Date createdDate;

    @UpdateTimestamp
    private Date updatedDate;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String phone;

    @Column(length = 11, nullable = false)
    private String cpf;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private WorkerType type;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, nullable = false)
    private WorkerStatus status;

    @Column(name = "user_id", nullable = false)
    private UUID userId;
}
