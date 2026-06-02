// Custom Service Worker for Revision Flow Matrix Pro
// Mimics high-priority background study notifications.

self.addEventListener('install', (event) => {
    console.log('[ServiceWorker] Installed Revision Flow Matrix Pro SW.');
    self.skipWaiting();
});

self.addEventListener('activate', (event) => {
    console.log('[ServiceWorker] Activated.');
    // Silence 'catch-up' alerts when the app first opens.
    console.log('[ServiceWorker] Calibrating spaced repetition matrix: Catch-up notifications silenced.');
});

// High-Priority Notification Trigger
self.addEventListener('push', (event) => {
    let rawData = "MATRIX REVISION ALERT: A topic is overdue for revision!";
    try {
        if (event.data) {
            rawData = event.data.text();
        }
    } catch (e) {
        console.error(e);
    }

    const title = 'REVISION MATRIX PRO';
    const options = {
        body: rawData,
        icon: 'icon.png',
        badge: 'badge.png',
        tag: 'revision-overdue',
        renotify: true,
        requireInteraction: true, // High-priority flag
        vibrate: [200, 100, 200, 100, 300], // Haptic alerts
        actions: [
            { action: 'study', title: 'Study Now ⚡' },
            { action: 'snooze', title: 'Snooze 10m' }
        ],
        data: {
            time: Date.now(),
            priority: 'CRITICAL_HIGH'
        }
    };

    event.waitUntil(
        self.registration.showNotification(title, options)
    );
});
