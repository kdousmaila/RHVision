import { Injectable } from '@angular/core';
import { HttpClient, HttpParams, HttpHeaders, HttpErrorResponse } from '@angular/common/http';
import { Observable, throwError, of } from 'rxjs';
import { catchError, tap, map } from 'rxjs/operators';
import { AuthService } from './auth.service'; // IMPORTANT: Ajoutez cette dépendance

export interface Formation {
    id: string;
    title: string;
    description: string;
    location: string;
    formateur: string;
    maxParticipants: number;
    startDate: string;
    endDate: string;
    startTime: string;
    endTime: string;
    certificateId: string;
    status: 'PLANIFIED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED';
    createdAt: string;
    updatedAt: string;
    createdBy: string;
    participants: string[];
    cost: number;
    category: string;
    skills: string;
    currentParticipants: number;
}

export interface FormationRequest {
    title: string;
    description: string;
    location: string;
    formateur: string;
    maxParticipants: number;
    startDate: string;
    endDate: string;
    startTime: string;
    endTime: string;
    cost: number;
    category: string;
    skills: string;
}

@Injectable({
    providedIn: 'root'
})
export class FormationService {
    private apiUrl = 'http://localhost:8081/api/formations';

    constructor(
        private http: HttpClient,
        private authService: AuthService // AJOUTÉ
    ) { }

    private getAuthHeaders(): HttpHeaders {
        const token = localStorage.getItem('authToken');

        if (token) {
            return new HttpHeaders({
                'Authorization': `Bearer ${token}`,
                'Content-Type': 'application/json'
            });
        }

        console.warn('No token found for formation request');
        return new HttpHeaders({
            'Content-Type': 'application/json'
        });
    }

    // ✅ CORRIGÉ : Méthode pour tous les utilisateurs
    getAllFormations(): Observable<Formation[]> {
        console.log('🔍 Getting all formations...');
        console.log('👤 User is employee?', this.authService.isEmployee());
        console.log('👤 User roles:', this.authService.getUserRoles());

        const headers = this.getAuthHeaders();

        // Selon le rôle, utiliser le bon endpoint
        if (this.authService.isEmployee()) {
            console.log('👷 Employee detected - using employee endpoint');
            return this.tryEmployeeEndpoints(headers);
        } else {
            console.log('🎯 HR/Manager detected - using main endpoint');
            return this.http.get<Formation[]>(this.apiUrl, { headers }).pipe(
                tap(formations => console.log(`✅ ${formations.length} formations loaded`)),
                catchError(this.handleFormationError.bind(this))
            );
        }
    }

    // ✅ NOUVELLE : Essayer différents endpoints pour les employés
    private tryEmployeeEndpoints(headers: HttpHeaders): Observable<Formation[]> {
        const endpoints = [
            this.apiUrl, // Essayer d'abord l'endpoint principal
            `${this.apiUrl}/employee` // Puis l'endpoint spécifique aux employés
        ];

        return this.http.get<Formation[]>(endpoints[0], { headers }).pipe(
            catchError((error: HttpErrorResponse) => {
                if (error.status === 403 && endpoints.length > 1) {
                    console.log('⚠️ 403 Forbidden - Trying employee endpoint...');
                    return this.http.get<Formation[]>(endpoints[1], { headers }).pipe(
                        tap(formations => console.log(`✅ Employee endpoint: ${formations.length} formations loaded`)),
                        catchError(this.handleFormationError.bind(this))
                    );
                }
                return this.handleFormationError(error);
            })
        );
    }

    // ✅ CORRIGÉ : Gestion d'erreur améliorée
    private handleFormationError(error: HttpErrorResponse): Observable<Formation[]> {
        console.error('❌ Formation API Error:', error);

        if (error.status === 403) {
            console.error('🔒 403 Forbidden - User does not have permission');
            console.error('👤 User roles:', this.authService.getUserRoles());
            console.error('🧾 Is employee?', this.authService.isEmployee());

            // Retourner un tableau vide avec un message d'erreur
            throw new Error('Vous n\'avez pas la permission de voir les formations. Contactez votre RH.');
        }

        if (error.status === 401) {
            console.error('🔐 401 Unauthorized - Invalid or expired token');
            throw new Error('Session expirée. Veuillez vous reconnecter.');
        }

        throw new Error(`Erreur lors du chargement des formations: ${error.message}`);
    }

    // ✅ CORRIGÉ : Alternative avec données mock pour le test
    getAllFormationsWithFallback(): Observable<Formation[]> {
        return this.getAllFormations().pipe(
            catchError(error => {
                console.log('⚠️ Using fallback mock data due to error:', error.message);
                return this.getMockFormations();
            })
        );
    }

    // ✅ NOUVELLE : Données mock pour le développement
    private getMockFormations(): Observable<Formation[]> {
        const mockFormations: Formation[] = [
            {
                id: '1',
                title: 'Formation Angular Avancé',
                description: 'Formation approfondie sur Angular et les bonnes pratiques',
                location: 'Salle de conférence A',
                formateur: 'Jean Dupont',
                maxParticipants: 20,
                startDate: '2024-03-15',
                endDate: '2024-03-17',
                startTime: '09:00',
                endTime: '17:00',
                certificateId: 'CERT-001',
                status: 'PLANIFIED',
                createdAt: '2024-01-10T10:00:00',
                updatedAt: '2024-01-10T10:00:00',
                createdBy: 'user-123',
                participants: ['emp-001', 'emp-002'],
                cost: 500,
                category: 'TECHNICAL',
                skills: 'Angular, TypeScript, RxJS',
                currentParticipants: 2
            },
            {
                id: '2',
                title: 'Gestion de Projet Agile',
                description: 'Formation sur les méthodologies Agile et Scrum',
                location: 'Salle de réunion B',
                formateur: 'Marie Martin',
                maxParticipants: 15,
                startDate: '2024-04-10',
                endDate: '2024-04-12',
                startTime: '09:30',
                endTime: '16:30',
                certificateId: 'CERT-002',
                status: 'PLANIFIED',
                createdAt: '2024-01-15T14:30:00',
                updatedAt: '2024-01-15T14:30:00',
                createdBy: 'user-456',
                participants: ['emp-003'],
                cost: 400,
                category: 'MANAGEMENT',
                skills: 'Agile, Scrum, Project Management',
                currentParticipants: 1
            },
            {
                id: '3',
                title: 'Communication Éfficace',
                description: 'Améliorer ses compétences en communication professionnelle',
                location: 'Salle de formation',
                formateur: 'Pierre Dubois',
                maxParticipants: 25,
                startDate: '2024-02-20',
                endDate: '2024-02-21',
                startTime: '10:00',
                endTime: '18:00',
                certificateId: 'CERT-003',
                status: 'COMPLETED',
                createdAt: '2023-12-01T09:00:00',
                updatedAt: '2024-02-22T10:00:00',
                createdBy: 'user-789',
                participants: ['emp-001', 'emp-002', 'emp-003', 'emp-004'],
                cost: 300,
                category: 'SOFT_SKILLS',
                skills: 'Communication, Presentation, Public Speaking',
                currentParticipants: 4
            }
        ];

        console.log('📝 Using mock data:', mockFormations.length, 'formations');
        return of(mockFormations);
    }

    // Les autres méthodes restent inchangées...
    getFormationById(id: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.get<Formation>(`${this.apiUrl}/${id}`, { headers });
    }

    createFormation(request: FormationRequest, createdById: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        const params = new HttpParams().set('createdById', createdById);
        return this.http.post<Formation>(this.apiUrl, request, { headers, params });
    }

    updateFormation(id: string, request: FormationRequest): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.put<Formation>(`${this.apiUrl}/${id}`, request, { headers });
    }

    deleteFormation(id: string): Observable<void> {
        const headers = this.getAuthHeaders();
        return this.http.delete<void>(`${this.apiUrl}/${id}`, { headers });
    }

    startFormation(id: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.post<Formation>(`${this.apiUrl}/${id}/start`, {}, { headers });
    }

    completeFormation(id: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.post<Formation>(`${this.apiUrl}/${id}/complete`, {}, { headers });
    }

    cancelFormation(id: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.post<Formation>(`${this.apiUrl}/${id}/cancel`, {}, { headers });
    }

    addParticipant(formationId: string, employeeId: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.post<Formation>(`${this.apiUrl}/${formationId}/participants/${employeeId}`, {}, { headers });
    }

    removeParticipant(formationId: string, employeeId: string): Observable<Formation> {
        const headers = this.getAuthHeaders();
        return this.http.delete<Formation>(`${this.apiUrl}/${formationId}/participants/${employeeId}`, { headers });
    }

    getFormationsByParticipant(employeeId: string): Observable<Formation[]> {
        const headers = this.getAuthHeaders();
        return this.http.get<Formation[]>(`${this.apiUrl}/participant/${employeeId}`, { headers });
    }

    getFormationsByStatus(status: string): Observable<Formation[]> {
        const headers = this.getAuthHeaders();
        return this.http.get<Formation[]>(`${this.apiUrl}/status/${status}`, { headers });
    }

    getFormationsByCategory(category: string): Observable<Formation[]> {
        const headers = this.getAuthHeaders();
        return this.http.get<Formation[]>(`${this.apiUrl}/category/${category}`, { headers });
    }

    searchFormations(keyword: string): Observable<Formation[]> {
        const headers = this.getAuthHeaders();
        const params = new HttpParams().set('keyword', keyword);
        return this.http.get<Formation[]>(`${this.apiUrl}/search`, { params, headers });
    }

    getUpcomingFormations(): Observable<Formation[]> {
        const headers = this.getAuthHeaders();
        return this.http.get<Formation[]>(`${this.apiUrl}/upcoming`, { headers });
    }

    getFormationCount(): Observable<number> {
        const headers = this.getAuthHeaders();
        return this.http.get<number>(`${this.apiUrl}/stats/count`, { headers });
    }
}