import { useEffect, useState } from 'react'
import { getAllMyAppointments } from '../services/appointmentApi.js'
import { getPendingCancellationNotices, markCancellationNoticesSeen } from '../services/appointmentNoticeStore.js'
import './patient-cancellation-notice.css'

const CLINIC_TIME_ZONE = 'America/Sao_Paulo'
const NOTICE_POLL_INTERVAL_MS = 5000

function formatDay(instant) {
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: CLINIC_TIME_ZONE,
    dateStyle: 'medium',
  }).format(new Date(instant))
}

function formatTime(instant) {
  return new Intl.DateTimeFormat('pt-BR', {
    timeZone: CLINIC_TIME_ZONE,
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(instant))
}

export default function PatientCancellationNotice({ user, onNavigate }) {
  const [appointments, setAppointments] = useState([])
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    let isMounted = true
    let requestInProgress = false

    async function refreshNotices() {
      if (requestInProgress || document.visibilityState !== 'visible') return
      requestInProgress = true

      try {
        const data = await getAllMyAppointments(controller.signal)
        if (isMounted) {
          setAppointments(getPendingCancellationNotices(data, user.id))
          setError('')
        }
      } catch (loadError) {
        if (isMounted && loadError.name !== 'AbortError') setError(loadError.message)
      } finally {
        requestInProgress = false
      }
    }

    refreshNotices()
    const intervalId = window.setInterval(refreshNotices, NOTICE_POLL_INTERVAL_MS)
    window.addEventListener('focus', refreshNotices)
    document.addEventListener('visibilitychange', refreshNotices)

    return () => {
      isMounted = false
      window.clearInterval(intervalId)
      window.removeEventListener('focus', refreshNotices)
      document.removeEventListener('visibilitychange', refreshNotices)
      controller.abort()
    }
  }, [user.id])

  function dismissNotices() {
    try {
      markCancellationNoticesSeen(user.id, appointments.map((appointment) => appointment.id))
      setAppointments([])
      return true
    } catch (storageError) {
      setError(`Não foi possível salvar que o aviso foi dispensado: ${storageError.message}`)
      return false
    }
  }

  function viewCancelledAppointments() {
    if (dismissNotices()) onNavigate('cancelled')
  }

  if (error) {
    return <p className="patient-cancellation-notice-error" role="alert">{error}</p>
  }

  if (appointments.length === 0) return null

  return (
    <aside className="patient-cancellation-notice" role="alert" aria-live="assertive">
      <div className="patient-cancellation-notice-copy">
        <strong>{appointments.length === 1 ? 'Uma consulta foi cancelada' : 'Consultas canceladas'}</strong>
        <ul>
          {appointments.map((appointment) => (
            <li key={appointment.id}>
              {appointment.doctorName} · {formatDay(appointment.startAt)} às {formatTime(appointment.startAt)}
              {appointment.cancellationReason && <span>Motivo: {appointment.cancellationReason}</span>}
            </li>
          ))}
        </ul>
      </div>
      <div className="patient-cancellation-notice-actions">
        <button type="button" onClick={viewCancelledAppointments}>Ver consultas canceladas</button>
        <button type="button" onClick={dismissNotices}>Dispensar</button>
      </div>
    </aside>
  )
}
