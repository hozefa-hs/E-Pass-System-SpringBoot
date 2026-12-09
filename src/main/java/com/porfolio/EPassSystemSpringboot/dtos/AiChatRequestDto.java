package com.porfolio.EPassSystemSpringboot.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.util.UUID;

@Data
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AiChatRequestDto {

    private UUID conversationId;

    @NotBlank(message = "Message to ask cannot be blank")
    @Size(max = 500, message = "Message cannot exceed 500 characters")
    private String message;

}
