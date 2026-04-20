import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { Router } from '@angular/router';
import { CommonModule } from '@angular/common';
import { Subscription } from 'rxjs';
import { WebSocketService } from '../../services/websocket.service';
import type { Notification } from '../../services/websocket.service';
import { NotificationService } from '../../services/notification.service';
import { AuthService } from '../../services/auth.service';

@Component({
    selector: 'app-notification',
    standalone: true,
    imports: [CommonModule],
    templateUrl: './notification.html',
    styleUrls: ['./notification.css']
})
export class NotificationComponent implements OnInit, OnDestroy {
    notifications: Notification[] = [];
    unreadCount = 0;
    showNotifications = false;
    isConnected = false;
    userId = '';

    private notificationSubscription?: Subscription;
    private connectionSubscription?: Subscription;
    private unreadCountSubscription?: Subscription;
    private authService = inject(AuthService);

    constructor(
        private webSocketService: WebSocketService,
        private notificationService: NotificationService,
        private router: Router,
    ) {}

    ngOnInit(): void {
        this.userId = this.authService.getCurrentUserId() || '';

        if (!this.userId) {
            console.warn('No user ID found for notifications');
            return;
        }

        // Get user roles and connect to WebSocket
        const userRoles = this.authService.getUserRoles() || [];
        this.webSocketService.connect(this.userId, userRoles);

        this.connectionSubscription = this.webSocketService.getConnectionStatus()
            .subscribe(status => {
                this.isConnected = status;
                if (status) {
                    this.loadNotifications();
                }
            });

        this.notificationSubscription = this.webSocketService.getNotifications()
            .subscribe(notification => {
                if (notification) {
                    console.log('New notification received:', notification.type);
                    this.notifications.unshift(notification);
                    this.notificationService.incrementUnreadCount();
                    this.showBrowserNotification(notification);
                    this.playNotificationSound();
                }
            });

        this.unreadCountSubscription = this.notificationService.getUnreadCountObservable()
            .subscribe(count => {
                this.unreadCount = count;
            });
    }

    ngOnDestroy(): void {
        this.notificationSubscription?.unsubscribe();
        this.connectionSubscription?.unsubscribe();
        this.unreadCountSubscription?.unsubscribe();
        this.webSocketService.disconnect();
    }

    loadNotifications(): void {
        this.notificationService.getUserNotifications(this.userId).subscribe({
            next: (notifications) => {
                this.notifications = notifications;
                console.log('Loaded notifications:', notifications.length);
            },
            error: (error) => {
                console.error('Error loading notifications:', error);
            }
        });

        this.notificationService.getUnreadCount(this.userId).subscribe({
            next: (count) => {
                this.unreadCount = count;
            }
        });
    }

    toggleNotifications(): void {
        this.showNotifications = !this.showNotifications;
    }

    handleNotificationClick(notification: Notification): void {
        console.log('Notification clicked:', notification.type);

        // Mark as read
        if (!notification.read) {
            this.notificationService.markAsRead(notification.id).subscribe({
                next: () => {
                    notification.read = true;
                },
                error: (err) => {
                    console.error('Error marking as read:', err);
                }
            });
        }

        // Navigate based on notification type
        if (notification.type === 'FORMATION_NEW') {
            console.log('Navigating to /formations...');
            this.router.navigate(['/formations']).then(success => {
                console.log('Navigation success:', success);
            }).catch(err => {
                console.error('Navigation error:', err);
            });
        } else if (notification.type === 'LEAVE_REQUEST') {
            this.router.navigate(['/conges/manage']);
        } else if (notification.type === 'LEAVE_APPROVED' || notification.type === 'LEAVE_REJECTED') {
            this.router.navigate(['/conges/my-requests']);
        }

        this.showNotifications = false;
    }

    viewAllNotifications(): void {
        this.router.navigate(['/notifications']);
        this.showNotifications = false;
    }

    getTimeAgo(dateString: string): string {
        const date = new Date(dateString);
        const now = new Date();
        const seconds = Math.floor((now.getTime() - date.getTime()) / 1000);

        if (seconds < 60) return 'Maintenant';
        if (seconds < 3600) return `Il y a ${Math.floor(seconds / 60)} minutes`;
        if (seconds < 86400) return `Il y a ${Math.floor(seconds / 3600)} heures`;
        if (seconds < 604800) return `Il y a ${Math.floor(seconds / 86400)} jours`;

        return date.toLocaleDateString('fr-FR');
    }

    private showBrowserNotification(notification: Notification): void {
        if ('Notification' in window && Notification.permission === 'granted') {
            new Notification(notification.title, {
                body: notification.message,
                icon: '/assets/notification-icon.png'
            });
        } else if ('Notification' in window && Notification.permission !== 'denied') {
            Notification.requestPermission().then(permission => {
                if (permission === 'granted') {
                    new Notification(notification.title, {
                        body: notification.message,
                        icon: '/assets/notification-icon.png'
                    });
                }
            });
        }
    }

    private playNotificationSound(): void {
        const audio = new Audio('/assets/notification-sound.mp3');
        audio.volume = 0.3;
        audio.play().catch(err => console.log('Could not play sound:', err));
    }
}