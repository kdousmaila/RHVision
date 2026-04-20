package com.mycompany.backend.event;

import com.mycompany.backend.entities.Formation;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

@Getter
public class FormationCreatedEvent extends ApplicationEvent {
    private final Formation formation;
    private final String createdByUserId;

    public FormationCreatedEvent(Object source, Formation formation, String createdByUserId) {
        super(source);
        this.formation = formation;
        this.createdByUserId = createdByUserId;
    }
}