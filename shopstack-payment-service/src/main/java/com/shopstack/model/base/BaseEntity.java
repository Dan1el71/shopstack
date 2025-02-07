package com.shopstack.model.base;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * Parent class for JPA Entities
 */
@Getter
@Setter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public class BaseEntity {

    /**
     * Entity's id.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Entity creation timestamp.
     */
    @CreatedDate
    @Column(nullable = true, updatable = false)
    private LocalDateTime createdAt;

    /**
     * Entity last modification timestamp.
     */
    @LastModifiedDate
    @Column(nullable = true)
    private LocalDateTime updatedAt;
}
