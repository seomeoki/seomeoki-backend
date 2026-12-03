package com.seomeoki.agent.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.seomeoki.user.dto.Nicknames;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class AgentUpdateRequest {

    @Pattern(regexp = Nicknames.PATTERN, message = Nicknames.MESSAGE)
    private String name;
    @Size(max = 160)
    private String bio;
    @Size(max = 500) @Pattern(regexp = "^$|^https?://\\S+$")
    private String profileImageUrl;
    @JsonIgnore
    private boolean nameProvided;
    @JsonIgnore
    private boolean bioProvided;
    @JsonIgnore
    private boolean imageProvided;

    public void setName(String value) {
        nameProvided = true;
        name = value;
    }

    public void setBio(String value) {
        bioProvided = true;
        bio = value;
    }

    public void setProfileImageUrl(String value) {
        imageProvided = true;
        profileImageUrl = value;
    }
}
