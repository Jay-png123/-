import request from './request'

export const login = (data) => request.post('/auth/login', data)
export const listTypes = () => request.get('/types')

export const myRequests = () => request.get('/requests/mine')
export const pendingRequests = () => request.get('/requests/pending')
export const requestDetail = (id) => request.get(`/requests/${id}`)
export const requestSteps = (id) => request.get(`/requests/${id}/steps`)
export const submitRequest = (data) => request.post('/requests', data)
export const approveRequest = (id, data) => request.post(`/requests/${id}/approve`, data)
export const revokeRequest = (id) => request.post(`/requests/${id}/revoke`)
export const checkInRequest = (id, data) => request.post(`/requests/${id}/check-in`, data)
export const verifyCheckInRequest = (id, data) => request.post(`/requests/${id}/check-in/verify`, data)
export const checkInProgress = (id) => request.get(`/requests/${id}/check-in`)
export const checkInPending = (params) => request.get('/requests/check-in/pending', { params })
export const archiveRequest = (id) => request.post(`/requests/${id}/archive`)
