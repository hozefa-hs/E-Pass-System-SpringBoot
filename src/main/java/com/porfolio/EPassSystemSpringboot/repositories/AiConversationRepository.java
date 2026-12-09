package com.porfolio.EPassSystemSpringboot.repositories;

import com.porfolio.EPassSystemSpringboot.entities.AiConversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AiConversationRepository extends JpaRepository<AiConversation, UUID> {

    Optional<AiConversation> findByConversationIdAndUser_UserId(UUID conversationId, Long userId);

    List<AiConversation> findAllByUser_UserIdOrderByUpdatedAtDesc(Long userId);

    boolean existsByConversationIdAndUser_UserId(UUID conversationId, Long userId);

}
