import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import InboxesView from './views/InboxesView.vue'

// Every path here must also be sent to index.html by the backend's SpaController.
export const routes: RouteRecordRaw[] = [
  { path: '/', name: 'inboxes', component: InboxesView },
  { path: '/new', name: 'new', component: () => import('./views/InboxFormView.vue') },
  {
    path: '/i/:id(\\d+)/settings',
    name: 'settings',
    component: () => import('./views/InboxFormView.vue'),
    props: (route) => ({ id: Number(route.params.id) }),
  },
  {
    path: '/i/:id(\\d+)/:rid(\\d+)?',
    name: 'inbox',
    component: () => import('./views/InboxView.vue'),
    props: (route) => ({
      id: Number(route.params.id),
      requestId: route.params.rid ? Number(route.params.rid) : null,
    }),
  },
  { path: '/:rest(.*)*', name: 'missing', component: () => import('./views/NotFoundView.vue') },
]

export const router = createRouter({ history: createWebHistory(), routes })
