const STORAGE_KEY_PREFIX = 'seenCancelledAppointmentNotices:'

function getSeenAppointmentIds(userId) {
  if (!userId) return new Set()
  return new Set((localStorage.getItem(`${STORAGE_KEY_PREFIX}${userId}`) || '').split(',').filter(Boolean))
}

export function getPendingCancellationNotices(appointments, userId) {
  const seenAppointmentIds = getSeenAppointmentIds(userId)
  const now = Date.now()

  return appointments.filter((appointment) => appointment.status === 'CANCELLED'
    && new Date(appointment.startAt).getTime() >= now
    && !seenAppointmentIds.has(appointment.id))
}

export function markCancellationNoticesSeen(userId, appointmentIds) {
  if (!userId || appointmentIds.length === 0) return

  const seenAppointmentIds = getSeenAppointmentIds(userId)
  appointmentIds.forEach((appointmentId) => seenAppointmentIds.add(appointmentId))
  localStorage.setItem(
    `${STORAGE_KEY_PREFIX}${userId}`,
    [...seenAppointmentIds].join(','),
  )
}
