import { Injectable, inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth.service';

export const formationGuard: CanActivateFn = (route, state) => {
    const authService = inject(AuthService);
    const router = inject(Router);

    console.log('📋 Formation Guard - Checking access...');

    // Vérifier d'abord si l'utilisateur est connecté
    if (!authService.isLoggedIn()) {
        console.log('❌ User not logged in - redirecting to login');
        router.navigate(['/login']);
        return false;
    }

    // Debug: Afficher les infos de l'utilisateur
    const userRoles = authService.getUserRoles();
    console.log('👤 User roles:', userRoles);
    console.log('🎯 isHR():', authService.isHR());
    console.log('🎯 isHRManager():', authService.isHRManager());
    console.log('👷 isEmployee():', authService.isEmployee());
    console.log('🔐 isLoggedIn():', authService.isLoggedIn());

    // ✅ TOUS les utilisateurs connectés peuvent accéder aux formations
    // Ceci inclut : RH, HR Manager, Employés, et tout autre utilisateur authentifié
    const canAccess = authService.isLoggedIn();

    console.log('🔐 Can access formations (isLoggedIn):', canAccess);

    if (canAccess) {
        console.log('✅ Access granted to formations');
        return true;
    }

    console.log('❌ Access denied to formations');
    router.navigate(['/unauthorized']);
    return false;
};