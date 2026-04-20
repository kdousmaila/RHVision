import { Injectable } from '@angular/core';
import { Client, StompConfig } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { BehaviorSubject, Observable } from 'rxjs';

export interface Notification {
    id: string;
    recipientId: string;
    senderId: string;
    senderName: string;
    type: string;
    title: string;
    message: string;
    relatedEntityId: string;
    read: boolean;
    createdAt: string;
}

@Injectable({
    providedIn: 'root'
})
export class WebSocketService {
    private stompClient: Client | null = null;
    private notificationSubject = new BehaviorSubject<Notification | null>(null);
    private connectionStatusSubject = new BehaviorSubject<boolean>(false);

    constructor() {}

    connect(userId: string, userRoles?: string[]): void {
        const endpoint = 'http://localhost:8081/ws-endpoint';

        const stompConfig: StompConfig = {
            webSocketFactory: () => new SockJS(endpoint),
            debug: (str) => console.log('STOMP:', str),
            reconnectDelay: 5000,
            heartbeatIncoming: 4000,
            heartbeatOutgoing: 4000,
        };

        this.stompClient = new Client(stompConfig);

        this.stompClient.onConnect = () => {
            console.log('Connected to WebSocket via SockJS');
            this.connectionStatusSubject.next(true);

            // USER PERSONAL NOTIFICATIONS
            this.stompClient?.subscribe(`/user/${userId}/queue/notifications`, (msg) => {
                const notif = JSON.parse(msg.body);
                console.log('Personal notification received:', notif.type);
                this.notificationSubject.next(notif);
            });

            // ROLE-BASED TOPICS
            if (userRoles && userRoles.length > 0) {
                const rolesLower = userRoles.map(r => r.toLowerCase());

                // Check if user is an employee (not HR, not Manager)
                const isEmployee = !rolesLower.some(r =>
                    r.includes('hr') || r.includes('role_rh') || r.includes('manager')
                );

                if (isEmployee) {
                    // Subscribe to employee topic for formation notifications
                    console.log('Subscribing to /topic/employees for formation notifications');
                    this.stompClient?.subscribe('/topic/employees', (msg) => {
                        const notif = JSON.parse(msg.body);
                        console.log('Employee formation notification:', notif.type);
                        this.notificationSubject.next(notif);
                    });
                }

                // RH topic
                const isRH = rolesLower.some(r => r.includes('rh') || r.includes('role_rh'));
                if (isRH) {
                    console.log('Subscribing to /topic/rh');
                    this.stompClient?.subscribe('/topic/rh', (msg) => {
                        const notif = JSON.parse(msg.body);
                        console.log('RH notification:', notif.type);
                        this.notificationSubject.next(notif);
                    });
                }

                // Manager topic (non-RH)
                const isManager = rolesLower.some(r => r.includes('manager')) && !isRH;
                if (isManager) {
                    console.log('Subscribing to /topic/managers');
                    this.stompClient?.subscribe('/topic/managers', (msg) => {
                        const notif = JSON.parse(msg.body);
                        console.log('Manager notification:', notif.type);
                        this.notificationSubject.next(notif);
                    });
                }
            }
        };

        this.stompClient.onWebSocketError = (err) => {
            console.error('WebSocket connection error:', err);
            this.connectionStatusSubject.next(false);
        };

        this.stompClient.onStompError = (frame) => {
            console.error('STOMP protocol error:', frame.headers['message']);
            console.error('Additional details:', frame.body);
            this.connectionStatusSubject.next(false);
        };

        this.stompClient.onDisconnect = () => {
            console.log('WebSocket disconnected');
            this.connectionStatusSubject.next(false);
        };

        this.stompClient.activate();
    }

    disconnect(): void {
        if (this.stompClient) {
            this.stompClient.deactivate();
            console.log('WebSocket service disconnected');
        }
        this.connectionStatusSubject.next(false);
    }

    getNotifications(): Observable<Notification | null> {
        return this.notificationSubject.asObservable();
    }

    getConnectionStatus(): Observable<boolean> {
        return this.connectionStatusSubject.asObservable();
    }
}