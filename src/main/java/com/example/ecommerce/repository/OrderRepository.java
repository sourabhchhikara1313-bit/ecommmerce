package com.example.ecommerce.repository;

import com.example.ecommerce.entity.CustomerOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    List<CustomerOrder> findAllByUserEmailOrderByCreatedAtDesc(String email);

    Optional<CustomerOrder> findByIdAndUserEmail(Long id, String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id and o.user.email = :email")
    Optional<CustomerOrder> findByIdAndUserEmailForUpdate(@Param("id") Long id,
                                                           @Param("email") String email);
}
