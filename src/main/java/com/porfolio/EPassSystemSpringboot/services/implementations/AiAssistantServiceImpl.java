package com.porfolio.EPassSystemSpringboot.services.implementations;

import com.porfolio.EPassSystemSpringboot.dtos.AiChatRequestDto;
import com.porfolio.EPassSystemSpringboot.dtos.AiChatResponseDto;
import com.porfolio.EPassSystemSpringboot.entities.AiConversation;
import com.porfolio.EPassSystemSpringboot.entities.Users;
import com.porfolio.EPassSystemSpringboot.exceptions.BusinessException;
import com.porfolio.EPassSystemSpringboot.exceptions.ResourceNotFoundException;
import com.porfolio.EPassSystemSpringboot.repositories.AiConversationRepository;
import com.porfolio.EPassSystemSpringboot.services.AiAssistantService;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
@RequiredArgsConstructor
public class AiAssistantServiceImpl implements AiAssistantService {

    private final ChatClient chatClient;
    private final AiConversationRepository aiConversationRepository;
    private final ChatMemory chatMemory;

    @Override
    @PreAuthorize("hasRole('PASSENGER')")
    public AiChatResponseDto aiAssistantChat(AiChatRequestDto requestDto) {

        // Retrieve the authenticated passenger from the Spring Security context.
        Users authenticatedUser = getAuthenticatedUser();

        // Determine whether the request starts a new conversation
        // or continues an existing one.
        boolean newConversation = requestDto.getConversationId() == null;

        // Create a new conversation or retrieve an existing conversation
        // after validating ownership against the authenticated passenger.
        AiConversation aiConversation = resolveConversation(requestDto.getConversationId(), authenticatedUser);

        // Obtain the conversation identifier used to associate messages
        // with their corresponding persistent chat memory.
        UUID activeConversationId = aiConversation.getConversationId();


        try {

            // Send the passenger's message to Gemini with the conversation context.
            // The memory advisor retrieves previous messages from PostgreSQL
            // and maintains conversation history for subsequent interactions.
            String reply = chatClient
                    .prompt()
                    .user(requestDto.getMessage())
                    .advisors(advisor -> advisor.param(
                            ChatMemory.CONVERSATION_ID,
                            activeConversationId.toString()
                    ))
                    .call()
                    .content();

            // Update and persist the last interaction timestamp
            // after successfully receiving the AI response.
            aiConversation.setUpdatedAt(Instant.now());
            aiConversationRepository.save(aiConversation);

            // Return the AI-generated reply along with the conversation ID
            // required by the client to continue the conversation.
            return new AiChatResponseDto(activeConversationId, reply);
        }
        catch (RuntimeException exception) {

            // Clean up incomplete newly created conversations when processing fails.
            // Existing conversations are excluded from cleanup to prevent
            // accidental loss of previously stored conversation history.
            if(newConversation) {
                chatMemory.clear(activeConversationId.toString());
                aiConversationRepository.deleteById(activeConversationId);
            }

            // Propagate the exception to the application's exception handling layer.
            throw exception;
        }

    }

    /*------------------Helper Methods------------------------*/

    /**
     * Retrieves the currently authenticated user from the Spring Security context.
     * Ensures that the request is authenticated and that the principal
     * represents a valid application user.
     */
    private Users getAuthenticatedUser() {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        // Reject unauthenticated requests or requests containing
        // an unexpected authentication principal.
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Users user)) {

            throw new AccessDeniedException("Authentication Required");
        }

        return user;

    }

    /**
     * Creates a new conversation or retrieves an existing conversation
     * belonging to the authenticated passenger.

     * Ownership validation prevents unauthorized access to conversations
     * belonging to other passengers.
     *
     * @param conversationId the existing conversation UUID, or null
     *                       to initiate a new conversation
     * @param user the authenticated user requesting the conversation
     * @return the newly created or existing authorized conversation
     * @throws ResourceNotFoundException if the requested conversation
     *         does not exist or does not belong to the authenticated user
     */
    private AiConversation resolveConversation(UUID conversationId, Users user) {

        // Create a new conversation when no conversation ID is provided.
        if (conversationId == null) {

            // Generate a unique conversation identifier and associate
            // the conversation with its authenticated owner.
            AiConversation aiConversation = AiConversation.builder()
                    .conversationId(UUID.randomUUID())
                    .user(user)
                    .build();

            // Persist conversation ownership in PostgreSQL to support
            // conversation reuse across application restarts.
            AiConversation newSavedConversation = aiConversationRepository.save(aiConversation);
            return newSavedConversation;
        }

        // Retrieve the existing conversation using both its UUID and owner ID.
        // This prevents Insecure Direct Object Reference (IDOR) vulnerabilities
        // by enforcing ownership validation before accessing chat memory.
        AiConversation existingAiConversation = aiConversationRepository.findByConversationIdAndUser_UserId(conversationId, user.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Ai Conversation not found"));

        return existingAiConversation;

    }
}
