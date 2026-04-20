package com.mycompany.backend.services.Impl;

import com.mycompany.backend.entities.Conge;
import com.mycompany.backend.entities.Employee;
import com.mycompany.backend.entities.Formation;
import com.mycompany.backend.entities.Notification;
import com.mycompany.backend.entities.ERole;
import com.mycompany.backend.repositories.EmployeeRepository;
import com.mycompany.backend.repositories.NotificationRepository;
import com.mycompany.backend.services.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final EmployeeRepository employeeRepository;
    private final SimpMessagingTemplate messagingTemplate;

    // ==================== MÉTHODES POUR LES FORMATIONS ====================
    @Override
    @Transactional
    public void notifyEmployeesAboutNewFormation(Formation formation, String createdByUserId) {
        log.info("=== DÉBUT NOTIFICATIONS FORMATION ===");
        log.info("Formation: {}", formation.getTitle());
        log.info("Créée par: {}", createdByUserId);

        try {
            // 1. Récupérer tous les employés
            List<Employee> allEmployees = employeeRepository.findAll();

            if (allEmployees.isEmpty()) {
                log.warn("Aucun employé trouvé pour les notifications");
                return;
            }

            log.info("Total employés dans la base: {}", allEmployees.size());

            // 2. Filtrer pour exclure les RH/Managers et le créateur
            List<Employee> employeesToNotify = allEmployees.stream()
                    .filter(emp -> {
                        if (emp.getId() == null || emp.getRoles() == null) {
                            return false;
                        }

                        boolean isHR = emp.getRoles().stream()
                                .anyMatch(role ->
                                        role.getName() == ERole.ROLE_HR ||
                                                role.getName() == ERole.ROLE_HRMANAGER);

                        boolean isCreator = emp.getId().equals(createdByUserId);

                        return !isHR && !isCreator;
                    })
                    .collect(Collectors.toList());

            log.info("Employés à notifier (RH exclus): {}", employeesToNotify.size());

            // 3. Créer et envoyer les notifications
            int successCount = 0;
            for (Employee employee : employeesToNotify) {
                try {
                    Notification notification = createFormationNotification(employee, formation);
                    Notification savedNotification = notificationRepository.save(notification);

                    // Envoyer via WebSocket
                    messagingTemplate.convertAndSendToUser(
                            employee.getId(),
                            "/queue/notifications",
                            savedNotification
                    );

                    successCount++;
                    log.debug("Notification envoyée à: {}", employee.getUsername());

                } catch (Exception e) {
                    log.error("Erreur pour l'employé {}: {}",
                            employee.getUsername(), e.getMessage());
                }
            }

            log.info("=== NOTIFICATIONS TERMINÉES ===");
            log.info("Succès: {}/{}", successCount, employeesToNotify.size());

        } catch (Exception e) {
            log.error("ERREUR CRITIQUE lors de l'envoi des notifications: {}",
                    e.getMessage(), e);
            throw new RuntimeException("Erreur lors de l'envoi des notifications", e);
        }
    }

    private Notification createFormationNotification(Employee employee, Formation formation) {
        Notification notification = new Notification();

        // Informations de base
        notification.setRecipientId(employee.getId());
        notification.setType("FORMATION_NEW");
        notification.setTitle("🎓 Nouvelle Formation Disponible");
        notification.setRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        notification.setRelatedEntityId(formation.getId());

        // Informations de l'expéditeur
        if (formation.getCreatedBy() != null && formation.getCreatedBy().getId() != null) {
            notification.setSenderId(formation.getCreatedBy().getId());
            notification.setSenderName(formation.getCreatedBy().getUsername() != null ?
                    formation.getCreatedBy().getUsername() : "RH");
        } else {
            notification.setSenderId("system");
            notification.setSenderName("RH Department");
        }

        // Construire le message détaillé
        StringBuilder messageBuilder = new StringBuilder();
        messageBuilder.append("Une nouvelle formation a été ajoutée par le département RH.\n\n");

        messageBuilder.append("📋 **Détails de la formation:**\n");
        messageBuilder.append("• **Titre:** ").append(formation.getTitle()).append("\n");

        if (formation.getDescription() != null && !formation.getDescription().isEmpty()) {
            messageBuilder.append("• **Description:** ").append(formation.getDescription()).append("\n");
        }

        if (formation.getStartDate() != null && formation.getEndDate() != null) {
            messageBuilder.append("• **Dates:** Du ")
                    .append(formation.getStartDate())
                    .append(" au ")
                    .append(formation.getEndDate())
                    .append("\n");
        }

        if (formation.getLocation() != null && !formation.getLocation().isEmpty()) {
            messageBuilder.append("• **Lieu:** ").append(formation.getLocation()).append("\n");
        }

        if (formation.getFormateur() != null && !formation.getFormateur().isEmpty()) {
            messageBuilder.append("• **Formateur:** ").append(formation.getFormateur()).append("\n");
        }

        if (formation.getCategory() != null && !formation.getCategory().isEmpty()) {
            messageBuilder.append("• **Catégorie:** ").append(formation.getCategory()).append("\n");
        }

        if (formation.getSkills() != null && !formation.getSkills().isEmpty()) {
            messageBuilder.append("• **Compétences visées:** ").append(formation.getSkills()).append("\n");
        }

        if (formation.getMaxParticipants() != null) {
            messageBuilder.append("• **Places disponibles:** ").append(formation.getMaxParticipants()).append("\n");
        }

        messageBuilder.append("\nℹ️ **Pour vous inscrire:** Contactez votre manager ou le département RH.");

        notification.setMessage(messageBuilder.toString());

        log.debug("Notification créée pour {}: {}", employee.getUsername(), notification.getTitle());
        return notification;
    }

    // ==================== MÉTHODES POUR LES CONGÉS ====================
    @Override
    @Transactional
    public void notifyManagerHrAboutNewLeaveRequest(Conge conge) {
        log.info("Notification pour nouvelle demande de congé: {}", conge.getId());

        try {
            // Trouver un RH Manager
            Employee managerHr = employeeRepository.findAll().stream()
                    .filter(emp -> emp.getRoles().stream()
                            .anyMatch(role -> role.getName() == ERole.ROLE_HRMANAGER))
                    .findFirst()
                    .orElseThrow(() -> new RuntimeException("Manager HR not found"));

            Employee employee = employeeRepository.findById(conge.getEmployeeId())
                    .orElseThrow(() -> new RuntimeException("Employee not found"));

            Notification notification = new Notification();
            notification.setRecipientId(managerHr.getId());
            notification.setSenderId(conge.getEmployeeId());
            notification.setSenderName(employee.getUsername());
            notification.setType("LEAVE_REQUEST");
            notification.setTitle("Nouvelle Demande de Congé");

            StringBuilder message = new StringBuilder();
            message.append(employee.getUsername())
                    .append(" a soumis une demande de congé ")
                    .append(conge.getType())
                    .append(".\n\n")
                    .append("📅 **Période:** Du ")
                    .append(conge.getStartDate())
                    .append(" au ")
                    .append(conge.getEndDate())
                    .append("\n")
                    .append("📝 **Raison:** ")
                    .append(conge.getReason() != null ? conge.getReason() : "Non spécifiée")
                    .append("\n\n")
                    .append("Veuillez examiner et approuver cette demande.");

            notification.setMessage(message.toString());
            notification.setRelatedEntityId(conge.getId());
            notification.setRead(false);
            notification.setCreatedAt(LocalDateTime.now());

            Notification savedNotification = notificationRepository.save(notification);

            // Send real-time notification via WebSocket
            messagingTemplate.convertAndSendToUser(
                    managerHr.getId(),
                    "/queue/notifications",
                    savedNotification
            );

            log.info("Notification envoyée au RH Manager {} pour la demande de congé de {}",
                    managerHr.getUsername(), employee.getUsername());

        } catch (Exception e) {
            log.error("Erreur lors de la notification pour la demande de congé: {}", e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void notifyHrAboutManagerApproval(Conge conge, String managerId, String managerName) {
        log.info("Notification pour approbation manager: {}", conge.getId());

        try {
            // Trouver un RH
            Employee hr = employeeRepository.findAll().stream()
                    .filter(emp -> emp.getRoles().stream()
                            .anyMatch(role -> role.getName() == ERole.ROLE_HR))
                    .findFirst()
                    .orElseThrow(() -> new RuntimeException("HR not found"));

            Employee employee = employeeRepository.findById(conge.getEmployeeId())
                    .orElseThrow(() -> new RuntimeException("Employee not found"));

            Notification notification = new Notification();
            notification.setRecipientId(hr.getId());
            notification.setSenderId(managerId);
            notification.setSenderName(managerName);
            notification.setType("LEAVE_APPROVED_BY_MANAGER");
            notification.setTitle("Demande de Congé Approuvée par Manager");

            StringBuilder message = new StringBuilder();
            message.append("✅ Le manager a approuvé la demande de congé de ")
                    .append(employee.getUsername())
                    .append(".\n\n")
                    .append("👤 **Employé:** ").append(employee.getUsername()).append("\n")
                    .append("📋 **Type:** ").append(conge.getType()).append("\n")
                    .append("📅 **Période:** Du ").append(conge.getStartDate())
                    .append(" au ").append(conge.getEndDate()).append("\n")
                    .append("👨‍💼 **Approuvé par:** ").append(managerName).append("\n\n")
                    .append("Veuillez procéder à la validation finale.");

            notification.setMessage(message.toString());
            notification.setRelatedEntityId(conge.getId());
            notification.setRead(false);
            notification.setCreatedAt(LocalDateTime.now());

            Notification savedNotification = notificationRepository.save(notification);

            messagingTemplate.convertAndSendToUser(
                    hr.getId(),
                    "/queue/notifications",
                    savedNotification
            );

            log.info("Notification envoyée au RH {} pour approbation manager", hr.getUsername());

        } catch (Exception e) {
            log.error("Erreur lors de la notification d'approbation manager: {}", e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void notifyEmployeeAboutManagerRejection(Conge conge, String managerId, String managerName) {
        log.info("Notification de rejet manager pour: {}", conge.getEmployeeId());

        try {
            Notification notification = new Notification();
            notification.setRecipientId(conge.getEmployeeId());
            notification.setSenderId(managerId);
            notification.setSenderName(managerName);
            notification.setType("LEAVE_REJECTED_BY_MANAGER");
            notification.setTitle("Demande de Congé Rejetée");

            StringBuilder message = new StringBuilder();
            message.append("❌ Votre demande de congé a été rejetée par votre manager.\n\n")
                    .append("📋 **Détails:**\n")
                    .append("• **Type:** ").append(conge.getType()).append("\n")
                    .append("• **Période:** Du ").append(conge.getStartDate())
                    .append(" au ").append(conge.getEndDate()).append("\n")
                    .append("• **Rejeté par:** ").append(managerName).append("\n");

            if (conge.getManagerRejectionReason() != null && !conge.getManagerRejectionReason().isEmpty()) {
                message.append("• **Raison du rejet:** ").append(conge.getManagerRejectionReason()).append("\n");
            } else {
                message.append("• **Raison du rejet:** Non spécifiée\n");
            }

            message.append("\nℹ️ Vous pouvez soumettre une nouvelle demande ou contacter votre manager pour plus d'informations.");

            notification.setMessage(message.toString());
            notification.setRelatedEntityId(conge.getId());
            notification.setRead(false);
            notification.setCreatedAt(LocalDateTime.now());

            Notification savedNotification = notificationRepository.save(notification);

            messagingTemplate.convertAndSendToUser(
                    conge.getEmployeeId(),
                    "/queue/notifications",
                    savedNotification
            );

            log.info("Notification de rejet envoyée à l'employé: {}", conge.getEmployeeId());

        } catch (Exception e) {
            log.error("Erreur lors de la notification de rejet manager: {}", e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void notifyEmployeeAboutHrApproval(Conge conge, String hrId, String hrName) {
        log.info("Notification d'approbation RH pour: {}", conge.getEmployeeId());

        try {
            Notification notification = new Notification();
            notification.setRecipientId(conge.getEmployeeId());
            notification.setSenderId(hrId);
            notification.setSenderName(hrName);
            notification.setType("LEAVE_APPROVED_BY_HR");
            notification.setTitle("✅ Demande de Congé Approuvée");

            StringBuilder message = new StringBuilder();
            message.append("🎉 Félicitations ! Votre demande de congé a été approuvée par le département RH.\n\n")
                    .append("📋 **Détails de l'approbation:**\n")
                    .append("• **Type de congé:** ").append(conge.getType()).append("\n")
                    .append("• **Période:** Du ").append(conge.getStartDate())
                    .append(" au ").append(conge.getEndDate()).append("\n")
                    .append("• **Approuvé par:** ").append(hrName).append("\n")
                    .append("• **Date d'approbation:** ").append(LocalDateTime.now().toLocalDate()).append("\n\n")
                    .append("ℹ️ **Informations importantes:**\n")
                    .append("- Assurez-vous d'informer vos collègues de votre absence.\n")
                    .append("- Transférez vos responsabilités si nécessaire.\n")
                    .append("- Profitez bien de votre congé !");

            notification.setMessage(message.toString());
            notification.setRelatedEntityId(conge.getId());
            notification.setRead(false);
            notification.setCreatedAt(LocalDateTime.now());

            Notification savedNotification = notificationRepository.save(notification);

            messagingTemplate.convertAndSendToUser(
                    conge.getEmployeeId(),
                    "/queue/notifications",
                    savedNotification
            );

            log.info("Notification d'approbation RH envoyée à l'employé: {}", conge.getEmployeeId());

        } catch (Exception e) {
            log.error("Erreur lors de la notification d'approbation RH: {}", e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void notifyEmployeeAboutHrRejection(Conge conge, String hrId, String hrName) {
        log.info("Notification de rejet RH pour: {}", conge.getEmployeeId());

        try {
            Notification notification = new Notification();
            notification.setRecipientId(conge.getEmployeeId());
            notification.setSenderId(hrId);
            notification.setSenderName(hrName);
            notification.setType("LEAVE_REJECTED_BY_HR");
            notification.setTitle("❌ Demande de Congé Rejetée");

            StringBuilder message = new StringBuilder();
            message.append("Votre demande de congé a été rejetée par le département RH.\n\n")
                    .append("📋 **Détails du rejet:**\n")
                    .append("• **Type:** ").append(conge.getType()).append("\n")
                    .append("• **Période:** Du ").append(conge.getStartDate())
                    .append(" au ").append(conge.getEndDate()).append("\n")
                    .append("• **Rejeté par:** ").append(hrName).append("\n");

            if (conge.getRhRejectionReason() != null && !conge.getRhRejectionReason().isEmpty()) {
                message.append("• **Raison du rejet:** ").append(conge.getRhRejectionReason()).append("\n");
            } else {
                message.append("• **Raison du rejet:** Non spécifiée\n");
            }

            message.append("\nℹ️ **Pour plus d'informations:**\n")
                    .append("- Contactez le département RH\n")
                    .append("- Vous pouvez soumettre une nouvelle demande avec des dates différentes\n")
                    .append("- Consultez la politique des congés de l'entreprise");

            notification.setMessage(message.toString());
            notification.setRelatedEntityId(conge.getId());
            notification.setRead(false);
            notification.setCreatedAt(LocalDateTime.now());

            Notification savedNotification = notificationRepository.save(notification);

            messagingTemplate.convertAndSendToUser(
                    conge.getEmployeeId(),
                    "/queue/notifications",
                    savedNotification
            );

            log.info("Notification de rejet RH envoyée à l'employé: {}", conge.getEmployeeId());

        } catch (Exception e) {
            log.error("Erreur lors de la notification de rejet RH: {}", e.getMessage(), e);
        }
    }

    // ==================== MÉTHODES DE RÉCUPÉRATION ====================
    @Override
    public List<Notification> getUserNotifications(String userId) {
        log.debug("Récupération des notifications pour l'utilisateur: {}", userId);
        try {
            List<Notification> notifications = notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId);
            log.debug("{} notifications trouvées pour {}", notifications.size(), userId);
            return notifications;
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des notifications: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<Notification> getUnreadNotifications(String userId) {
        log.debug("Récupération des notifications non lues pour: {}", userId);
        try {
            List<Notification> notifications = notificationRepository.findByRecipientIdAndReadOrderByCreatedAtDesc(userId, false);
            log.debug("{} notifications non lues trouvées pour {}", notifications.size(), userId);
            return notifications;
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des notifications non lues: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public long getUnreadCount(String userId) {
        try {
            long count = notificationRepository.countByRecipientIdAndRead(userId, false);
            log.debug("Compteur non lu pour {}: {}", userId, count);
            return count;
        } catch (Exception e) {
            log.error("Erreur lors du comptage des notifications non lues: {}", e.getMessage());
            return 0;
        }
    }

    @Override
    @Transactional
    public void markAsRead(String notificationId) {
        log.debug("Marquer comme lu: {}", notificationId);
        try {
            Notification notification = notificationRepository.findById(notificationId)
                    .orElseThrow(() -> new RuntimeException("Notification not found: " + notificationId));
            notification.setRead(true);
            notificationRepository.save(notification);
            log.debug("Notification {} marquée comme lue", notificationId);
        } catch (Exception e) {
            log.error("Erreur lors du marquage comme lu: {}", e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public void markAllAsRead(String userId) {
        log.debug("Marquer toutes comme lues pour: {}", userId);
        try {
            List<Notification> notifications = notificationRepository.findByRecipientIdAndReadOrderByCreatedAtDesc(userId, false);
            if (!notifications.isEmpty()) {
                notifications.forEach(n -> n.setRead(true));
                notificationRepository.saveAll(notifications);
                log.debug("{} notifications marquées comme lues pour {}", notifications.size(), userId);
            } else {
                log.debug("Aucune notification non lue pour {}", userId);
            }
        } catch (Exception e) {
            log.error("Erreur lors du marquage de toutes les notifications comme lues: {}", e.getMessage(), e);
        }
    }
}