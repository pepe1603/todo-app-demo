package com.pepe1603dev.todoapp.repository;

import com.pepe1603dev.todoapp.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    /** Sin distinguir mayúsculas: Ana@x.com y ana@x.com son el mismo email (y la misma cuenta). */
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(@Param("email") String email);
}
