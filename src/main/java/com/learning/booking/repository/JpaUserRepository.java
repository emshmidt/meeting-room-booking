package com.learning.booking.repository;

import com.learning.booking.domain.User;
import com.learning.booking.persistence.entity.UserEntity;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Profile("postgres")
public class JpaUserRepository implements UserRepository {
    private final UserJpaRepository userJpaRepository;

    public JpaUserRepository(UserJpaRepository userJpaRepository) {
        this.userJpaRepository = userJpaRepository;
    }

    private User toDomain(UserEntity entity) {
        return new User(
                entity.getId(), entity.getName(), entity.getEmail(), entity.getRole()
        );
    }


    @Override
    public void save(User user) {
        throw new UnsupportedOperationException("PostgreSQL write operation is not implemented yet");
    }

    @Override
    public Optional<User> findById(UUID id) {
        return userJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public List<User> findAll() {
        return userJpaRepository.findAll().stream().map(this::toDomain).toList();
    }
}
