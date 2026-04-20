package com.mycompany.backend.services.Impl;

import com.mycompany.backend.dto.FormationRequestDTO;
import com.mycompany.backend.dto.FormationResponseDTO;
import com.mycompany.backend.entities.Employee;
import com.mycompany.backend.entities.Formation;
import com.mycompany.backend.entities.ERole;
import com.mycompany.backend.event.FormationCreatedEvent;
import com.mycompany.backend.repositories.FormationRepository;
import com.mycompany.backend.services.EmployeeService;
import com.mycompany.backend.services.FormationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.ExampleMatcher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FormationServiceImpl implements FormationService {

    private final FormationRepository formationRepository;
    private final EmployeeService employeeService;
    private final ApplicationEventPublisher eventPublisher;

    // ==================== CRÉATION DE FORMATION ====================
    @Override
    @Transactional
    public FormationResponseDTO createFormation(FormationRequestDTO request, String createdById) {
        log.info("=== DÉBUT CRÉATION FORMATION ===");
        log.info("Titre: {}", request.getTitle());
        log.info("Créé par ID: {}", createdById);
        log.info("Dates: {} - {}", request.getStartDate(), request.getEndDate());
        log.info("Lieu: {}", request.getLocation());

        try {
            // 1. Vérifier que le créateur existe
            Employee createdBy = employeeService.getEmployeeById(createdById)
                    .orElseThrow(() -> {
                        log.error("Employé non trouvé avec ID: {}", createdById);
                        return new RuntimeException("Employé RH non trouvé avec ID: " + createdById);
                    });

            log.info("Créateur trouvé: {} (Email: {})",
                    createdBy.getUsername(), createdBy.getEmail());

            // 2. Vérifier les permissions (doit être RH ou HR Manager)
            boolean isHR = createdBy.getRoles().stream()
                    .anyMatch(role -> {
                        if (role == null || role.getName() == null) {
                            return false;
                        }
                        return role.getName() == ERole.ROLE_HR ||
                                role.getName() == ERole.ROLE_HRMANAGER;
                    });

            log.info("Vérification permissions: isHR = {}", isHR);
            log.info("Rôles de l'utilisateur: {}",
                    createdBy.getRoles().stream()
                            .map(role -> role.getName().name())
                            .collect(Collectors.joining(", ")));

            if (!isHR) {
                String errorMsg = "Seuls les RH peuvent créer des formations. Rôle utilisateur: " +
                        createdBy.getRoles().stream()
                                .map(role -> role.getName().name())
                                .collect(Collectors.joining(", "));
                log.error(errorMsg);
                throw new RuntimeException(errorMsg);
            }

            // 3. Validation des données
            if (request.getTitle() == null || request.getTitle().trim().isEmpty()) {
                throw new RuntimeException("Le titre de la formation est requis");
            }

            if (request.getStartDate() == null) {
                throw new RuntimeException("La date de début est requise");
            }

            if (request.getEndDate() == null) {
                throw new RuntimeException("La date de fin est requise");
            }

            if (request.getStartDate().isAfter(request.getEndDate())) {
                throw new RuntimeException("La date de début doit être avant la date de fin");
            }

            if (request.getStartDate().isBefore(LocalDate.now())) {
                throw new RuntimeException("La date de début ne peut pas être dans le passé");
            }

            // 4. Créer l'entité Formation
            Formation formation = new Formation();

            // Informations de base
            formation.setTitle(request.getTitle().trim());
            formation.setDescription(request.getDescription() != null ?
                    request.getDescription().trim() : "");
            formation.setLocation(request.getLocation() != null ?
                    request.getLocation().trim() : "");
            formation.setFormateur(request.getFormateur() != null ?
                    request.getFormateur().trim() : "");

            // Dates et heures
            formation.setStartDate(request.getStartDate());
            formation.setEndDate(request.getEndDate());
            formation.setStartTime(request.getStartTime() != null ?
                    request.getStartTime().trim() : "09:00");
            formation.setEndTime(request.getEndTime() != null ?
                    request.getEndTime().trim() : "17:00");

            // Informations supplémentaires
            formation.setMaxParticipants(request.getMaxParticipants() != null ?
                    request.getMaxParticipants() : 20);
            formation.setCost(request.getCost() != null ? request.getCost() : 0.0);
            formation.setCategory(request.getCategory() != null ?
                    request.getCategory().trim() : "Général");
            formation.setSkills(request.getSkills() != null ?
                    request.getSkills().trim() : "");

            // Métadonnées
            formation.setCreatedBy(createdBy);
            formation.setStatus(Formation.FormationStatus.PLANIFIED);
            formation.setCreatedAt(LocalDateTime.now());
            formation.setUpdatedAt(LocalDateTime.now());

            // 5. Sauvegarder la formation
            log.info("Sauvegarde de la formation dans la base de données...");
            Formation saved = formationRepository.save(formation);
            log.info("Formation créée avec succès - ID: {}", saved.getId());

            // Log des détails
            log.info("Détails formation sauvegardée:");
            log.info("- ID: {}", saved.getId());
            log.info("- Titre: {}", saved.getTitle());
            log.info("- Statut: {}", saved.getStatus());
            log.info("- Créé par: {}", saved.getCreatedBy() != null ?
                    saved.getCreatedBy().getUsername() : "N/A");
            log.info("- Participants max: {}", saved.getMaxParticipants());
            log.info("- Coût: {} TND", saved.getCost());

            // 6. Convertir en DTO pour la réponse
            FormationResponseDTO response = new FormationResponseDTO(saved);
            log.info("FormationResponseDTO créé avec ID: {}", response.getId());

            // 7. 🔥 PUBLIER L'ÉVÉNEMENT POUR LES NOTIFICATIONS
            log.info("Publication de l'événement FormationCreatedEvent...");
            try {
                FormationCreatedEvent event = new FormationCreatedEvent(this, saved, createdById);
                eventPublisher.publishEvent(event);
                log.info("✅ Événement FormationCreatedEvent publié avec succès");
                log.info("   - Formation ID: {}", saved.getId());
                log.info("   - Créateur ID: {}", createdById);
            } catch (Exception e) {
                log.error("❌ Erreur lors de la publication de l'événement: {}", e.getMessage(), e);
                // On continue quand même, la formation a été créée
            }

            log.info("=== FORMATION CRÉÉE AVEC SUCCÈS ===");
            return response;

        } catch (RuntimeException e) {
            log.error("❌ Erreur de validation ou métier: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("❌ Erreur inattendue lors de la création de la formation: {}", e.getMessage(), e);
            throw new RuntimeException("Erreur lors de la création de la formation: " + e.getMessage(), e);
        }
    }

    // ==================== RÉCUPÉRATION DES FORMATIONS ====================
    @Override
    @Transactional(readOnly = true)
    public FormationResponseDTO getFormationById(String id) {
        log.info("Récupération de la formation par ID: {}", id);

        try {
            Formation formation = formationRepository.findById(id)
                    .orElseThrow(() -> {
                        log.error("Formation non trouvée avec ID: {}", id);
                        return new RuntimeException("Formation non trouvée avec ID: " + id);
                    });

            log.info("Formation trouvée: {} (Statut: {})",
                    formation.getTitle(), formation.getStatus());

            return new FormationResponseDTO(formation);
        } catch (Exception e) {
            log.error("Erreur lors de la récupération de la formation {}: {}", id, e.getMessage());
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> getAllFormations() {
        log.info("Récupération de toutes les formations");

        try {
            List<Formation> formations = formationRepository.findAll();
            log.info("{} formations trouvées", formations.size());

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la récupération de toutes les formations: {}", e.getMessage());
            throw new RuntimeException("Erreur lors de la récupération des formations", e);
        }
    }

    // ==================== MISE À JOUR DES FORMATIONS ====================
    @Override
    @Transactional
    public FormationResponseDTO updateFormation(String id, FormationRequestDTO request) {
        log.info("Mise à jour de la formation: {}", id);
        log.info("Nouveau titre: {}", request.getTitle());

        try {
            // 1. Vérifier que la formation existe
            Formation formation = formationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + id));

            // 2. Mettre à jour les champs
            if (request.getTitle() != null && !request.getTitle().trim().isEmpty()) {
                formation.setTitle(request.getTitle().trim());
            }

            if (request.getDescription() != null) {
                formation.setDescription(request.getDescription().trim());
            }

            if (request.getLocation() != null) {
                formation.setLocation(request.getLocation().trim());
            }

            if (request.getFormateur() != null) {
                formation.setFormateur(request.getFormateur().trim());
            }

            if (request.getMaxParticipants() != null) {
                formation.setMaxParticipants(request.getMaxParticipants());
            }

            if (request.getStartDate() != null) {
                formation.setStartDate(request.getStartDate());
            }

            if (request.getEndDate() != null) {
                formation.setEndDate(request.getEndDate());
            }

            if (request.getStartTime() != null) {
                formation.setStartTime(request.getStartTime().trim());
            }

            if (request.getEndTime() != null) {
                formation.setEndTime(request.getEndTime().trim());
            }

            if (request.getCost() != null) {
                formation.setCost(request.getCost());
            }

            if (request.getCategory() != null) {
                formation.setCategory(request.getCategory().trim());
            }

            if (request.getSkills() != null) {
                formation.setSkills(request.getSkills().trim());
            }

            // 3. Mettre à jour la date de modification
            formation.setUpdatedAt(LocalDateTime.now());

            // 4. Sauvegarder les modifications
            Formation updated = formationRepository.save(formation);
            log.info("Formation mise à jour avec succès: {}", id);

            return new FormationResponseDTO(updated);
        } catch (Exception e) {
            log.error("Erreur lors de la mise à jour de la formation {}: {}", id, e.getMessage());
            throw new RuntimeException("Erreur lors de la mise à jour de la formation", e);
        }
    }

    // ==================== SUPPRESSION DES FORMATIONS ====================
    @Override
    @Transactional
    public void deleteFormation(String id) {
        log.info("Suppression de la formation: {}", id);

        try {
            // Vérifier que la formation existe
            Formation formation = formationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + id));

            // Supprimer la formation
            formationRepository.delete(formation);
            log.info("Formation supprimée avec succès: {}", id);
        } catch (Exception e) {
            log.error("Erreur lors de la suppression de la formation {}: {}", id, e.getMessage());
            throw new RuntimeException("Erreur lors de la suppression de la formation", e);
        }
    }

    // ==================== GESTION DU STATUT ====================
    @Override
    @Transactional
    public FormationResponseDTO startFormation(String id) {
        log.info("Démarrage de la formation: {}", id);

        try {
            Formation formation = formationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + id));

            // Vérifier que la formation peut être démarrée
            if (formation.getStatus() != Formation.FormationStatus.PLANIFIED) {
                throw new RuntimeException("La formation ne peut être démarrée. Statut actuel: " + formation.getStatus());
            }

            formation.setStatus(Formation.FormationStatus.IN_PROGRESS);
            formation.setUpdatedAt(LocalDateTime.now());

            Formation updated = formationRepository.save(formation);
            log.info("Formation démarrée avec succès: {}", id);

            return new FormationResponseDTO(updated);
        } catch (Exception e) {
            log.error("Erreur lors du démarrage de la formation {}: {}", id, e.getMessage());
            throw e;
        }
    }

    @Override
    @Transactional
    public FormationResponseDTO completeFormation(String id) {
        log.info("Finalisation de la formation: {}", id);

        try {
            Formation formation = formationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + id));

            // Vérifier que la formation peut être complétée
            if (formation.getStatus() != Formation.FormationStatus.IN_PROGRESS) {
                throw new RuntimeException("La formation ne peut être complétée. Statut actuel: " + formation.getStatus());
            }

            formation.setStatus(Formation.FormationStatus.COMPLETED);
            formation.setUpdatedAt(LocalDateTime.now());

            Formation updated = formationRepository.save(formation);
            log.info("Formation complétée avec succès: {}", id);

            return new FormationResponseDTO(updated);
        } catch (Exception e) {
            log.error("Erreur lors de la finalisation de la formation {}: {}", id, e.getMessage());
            throw e;
        }
    }

    @Override
    @Transactional
    public FormationResponseDTO cancelFormation(String id) {
        log.info("Annulation de la formation: {}", id);

        try {
            Formation formation = formationRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + id));

            // Vérifier que la formation peut être annulée
            if (formation.getStatus() == Formation.FormationStatus.COMPLETED) {
                throw new RuntimeException("Impossible d'annuler une formation déjà complétée");
            }

            formation.setStatus(Formation.FormationStatus.CANCELLED);
            formation.setUpdatedAt(LocalDateTime.now());

            Formation updated = formationRepository.save(formation);
            log.info("Formation annulée avec succès: {}", id);

            return new FormationResponseDTO(updated);
        } catch (Exception e) {
            log.error("Erreur lors de l'annulation de la formation {}: {}", id, e.getMessage());
            throw e;
        }
    }

    // ==================== GESTION DES PARTICIPANTS ====================
    @Override
    @Transactional
    public FormationResponseDTO addParticipant(String formationId, String employeeId) {
        log.info("Ajout du participant {} à la formation {}", employeeId, formationId);

        try {
            // 1. Vérifier que la formation existe
            Formation formation = formationRepository.findById(formationId)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + formationId));

            // 2. Vérifier que l'employé existe
            Employee employee = employeeService.getEmployeeById(employeeId)
                    .orElseThrow(() -> new RuntimeException("Employé non trouvé avec ID: " + employeeId));

            // 3. Vérifier si la formation est complète
            if (formation.getMaxParticipants() != null &&
                    formation.getParticipants().size() >= formation.getMaxParticipants()) {
                throw new RuntimeException("La formation est complète. Participants maximum: " + formation.getMaxParticipants());
            }

            // 4. Vérifier si l'employé est déjà inscrit
            if (formation.getParticipants().contains(employee)) {
                throw new RuntimeException("L'employé est déjà inscrit à cette formation");
            }

            // 5. Ajouter l'employé
            formation.getParticipants().add(employee);
            formation.setUpdatedAt(LocalDateTime.now());

            Formation updated = formationRepository.save(formation);
            log.info("Participant {} ajouté avec succès à la formation {}", employee.getUsername(), formationId);

            return new FormationResponseDTO(updated);
        } catch (Exception e) {
            log.error("Erreur lors de l'ajout du participant {} à la formation {}: {}",
                    employeeId, formationId, e.getMessage());
            throw e;
        }
    }

    @Override
    @Transactional
    public FormationResponseDTO removeParticipant(String formationId, String employeeId) {
        log.info("Retrait du participant {} de la formation {}", employeeId, formationId);

        try {
            Formation formation = formationRepository.findById(formationId)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée avec ID: " + formationId));

            Employee employee = employeeService.getEmployeeById(employeeId)
                    .orElseThrow(() -> new RuntimeException("Employé non trouvé avec ID: " + employeeId));

            if (!formation.getParticipants().contains(employee)) {
                throw new RuntimeException("L'employé n'est pas inscrit à cette formation");
            }

            formation.getParticipants().remove(employee);
            formation.setUpdatedAt(LocalDateTime.now());

            Formation updated = formationRepository.save(formation);
            log.info("Participant {} retiré avec succès de la formation {}", employee.getUsername(), formationId);

            return new FormationResponseDTO(updated);
        } catch (Exception e) {
            log.error("Erreur lors du retrait du participant {} de la formation {}: {}",
                    employeeId, formationId, e.getMessage());
            throw e;
        }
    }

    // ==================== RECHERCHE ET FILTRAGE ====================
    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> getFormationsByParticipant(String employeeId) {
        log.info("Récupération des formations pour le participant: {}", employeeId);

        try {
            // Vérifier que l'employé existe
            employeeService.getEmployeeById(employeeId)
                    .orElseThrow(() -> new RuntimeException("Employé non trouvé avec ID: " + employeeId));

            // Recherche manuelle des formations par participant
            List<Formation> allFormations = formationRepository.findAll();
            List<Formation> formations = allFormations.stream()
                    .filter(formation -> formation.getParticipants().stream()
                            .anyMatch(emp -> emp.getId().equals(employeeId)))
                    .collect(Collectors.toList());

            log.info("{} formations trouvées pour le participant {}", formations.size(), employeeId);

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des formations pour le participant {}: {}",
                    employeeId, e.getMessage());
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> getFormationsByStatus(Formation.FormationStatus status) {
        log.info("Récupération des formations par statut: {}", status);

        try {
            List<Formation> formations = formationRepository.findByStatus(status);
            log.info("{} formations trouvées avec le statut {}", formations.size(), status);

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des formations par statut {}: {}", status, e.getMessage());
            throw new RuntimeException("Erreur lors de la récupération des formations par statut", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> getFormationsByCategory(String category) {
        log.info("Récupération des formations par catégorie: {}", category);

        try {
            // Utiliser ExampleMatcher pour la recherche insensible à la casse
            Formation exampleFormation = new Formation();
            exampleFormation.setCategory(category);

            ExampleMatcher matcher = ExampleMatcher.matching()
                    .withIgnoreCase()
                    .withStringMatcher(ExampleMatcher.StringMatcher.CONTAINING);

            Example<Formation> example = Example.of(exampleFormation, matcher);
            List<Formation> formations = formationRepository.findAll(example);

            log.info("{} formations trouvées dans la catégorie {}", formations.size(), category);

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des formations par catégorie {}: {}", category, e.getMessage());
            throw new RuntimeException("Erreur lors de la récupération des formations par catégorie", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> searchFormations(String keyword) {
        log.info("Recherche de formations avec le mot-clé: {}", keyword);

        try {
            if (keyword == null || keyword.trim().isEmpty()) {
                return getAllFormations();
            }

            // Recherche manuelle par titre ou description
            List<Formation> allFormations = formationRepository.findAll();
            String searchTerm = keyword.trim().toLowerCase();

            List<Formation> formations = allFormations.stream()
                    .filter(formation ->
                            (formation.getTitle() != null && formation.getTitle().toLowerCase().contains(searchTerm)) ||
                                    (formation.getDescription() != null && formation.getDescription().toLowerCase().contains(searchTerm)) ||
                                    (formation.getFormateur() != null && formation.getFormateur().toLowerCase().contains(searchTerm)) ||
                                    (formation.getCategory() != null && formation.getCategory().toLowerCase().contains(searchTerm)) ||
                                    (formation.getSkills() != null && formation.getSkills().toLowerCase().contains(searchTerm))
                    )
                    .collect(Collectors.toList());

            log.info("{} formations trouvées pour la recherche '{}'", formations.size(), keyword);

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la recherche de formations avec '{}': {}", keyword, e.getMessage());
            throw new RuntimeException("Erreur lors de la recherche de formations", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> getUpcomingFormations() {
        log.info("Récupération des formations à venir");

        try {
            List<Formation> allFormations = formationRepository.findAll();
            List<Formation> formations = allFormations.stream()
                    .filter(formation ->
                            formation.getStartDate() != null &&
                                    formation.getStartDate().isAfter(LocalDate.now()) &&
                                    formation.getStatus() == Formation.FormationStatus.PLANIFIED
                    )
                    .collect(Collectors.toList());

            log.info("{} formations à venir trouvées", formations.size());

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des formations à venir: {}", e.getMessage());
            throw new RuntimeException("Erreur lors de la récupération des formations à venir", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long getFormationCount() {
        try {
            long count = formationRepository.count();
            log.info("Nombre total de formations: {}", count);
            return count;
        } catch (Exception e) {
            log.error("Erreur lors du comptage des formations: {}", e.getMessage());
            throw new RuntimeException("Erreur lors du comptage des formations", e);
        }
    }

    // ==================== MÉTHODES UTILITAIRES ====================

    /**
     * Vérifie si un employé est inscrit à une formation
     */
    @Override
    @Transactional(readOnly = true)
    public boolean isEmployeeEnrolled(String formationId, String employeeId) {
        try {
            Formation formation = formationRepository.findById(formationId)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée"));

            return formation.getParticipants().stream()
                    .anyMatch(emp -> emp.getId().equals(employeeId));
        } catch (Exception e) {
            log.error("Erreur lors de la vérification de l'inscription: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Récupère le nombre de places disponibles
     */
    @Override
    @Transactional(readOnly = true)
    public int getAvailableSeats(String formationId) {
        try {
            Formation formation = formationRepository.findById(formationId)
                    .orElseThrow(() -> new RuntimeException("Formation non trouvée"));

            if (formation.getMaxParticipants() == null) {
                return Integer.MAX_VALUE;
            }

            int enrolled = formation.getParticipants().size();
            return Math.max(0, formation.getMaxParticipants() - enrolled);
        } catch (Exception e) {
            log.error("Erreur lors du calcul des places disponibles: {}", e.getMessage());
            return 0;
        }
    }

    /**
     * Récupère les formations par formateur
     */
    @Override
    @Transactional(readOnly = true)
    public List<FormationResponseDTO> getFormationsByFormateur(String formateurName) {
        log.info("Récupération des formations par formateur: {}", formateurName);

        try {
            // Utiliser ExampleMatcher pour la recherche
            Formation exampleFormation = new Formation();
            exampleFormation.setFormateur(formateurName);

            ExampleMatcher matcher = ExampleMatcher.matching()
                    .withIgnoreCase()
                    .withStringMatcher(ExampleMatcher.StringMatcher.CONTAINING);

            Example<Formation> example = Example.of(exampleFormation, matcher);
            List<Formation> formations = formationRepository.findAll(example);

            log.info("{} formations trouvées pour le formateur {}", formations.size(), formateurName);

            return formations.stream()
                    .map(FormationResponseDTO::new)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("Erreur lors de la récupération des formations par formateur: {}", e.getMessage());
            throw new RuntimeException("Erreur lors de la récupération des formations par formateur", e);
        }
    }
}