package com.mycompany.backend.listener;

import com.mycompany.backend.entities.Formation;
import com.mycompany.backend.event.FormationCreatedEvent;
import com.mycompany.backend.services.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FormationNotificationListener {

    private final NotificationService notificationService;

    @EventListener
    @Async
    public void handleFormationCreated(FormationCreatedEvent event) {
        log.info("=== ÉVÉNEMENT FORMATION CRÉÉE REÇU ===");

        Formation formation = event.getFormation();
        String createdByUserId = event.getCreatedByUserId();

        log.info("Formation ID: {}", formation.getId());
        log.info("Formation Titre: {}", formation.getTitle());
        log.info("Créée par User ID: {}", createdByUserId);

        try {
            // Appeler le service de notification
            notificationService.notifyEmployeesAboutNewFormation(formation, createdByUserId);

            log.info("=== TRAITEMENT ÉVÉNEMENT TERMINÉ ===");

        } catch (Exception e) {
            log.error("ERREUR lors du traitement de l'événement FormationCreatedEvent: {}",
                    e.getMessage(), e);
        }
    }
}