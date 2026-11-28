import { useState } from 'react'
import { ShieldCheck, Stethoscope, UserRound } from 'lucide-react'
import LoginForm from '../components/LoginForm.jsx'
import LoginButton from '../components/LoginButton.jsx'
import TervisBrand from '../components/TervisBrand.jsx'
import './login.css'

export default function Login({ onLogin, onRegister }) {
  const [accessRole, setAccessRole] = useState('PATIENT')
  const isDoctorLogin = accessRole === 'DOCTOR'
  const isAdminLogin = accessRole === 'ADMIN'

  return (
    <main className="login-page">
      <div className="login-layout">
        <section className="login-mobile-header" aria-label="Tervis">
          <TervisBrand />
          <p>Cuidar de você ficou mais simples</p>
        </section>

        <section className="login-promo">
          <p className="login-promo-kicker">SAÚDE MAIS PERTO</p>
          <h1>Cuidar de você<br />ficou mais simples.</h1>
          <p className="login-promo-copy">
            Encontre médicos, marque consultas, veja avaliações e acesse seu histórico e exames, tudo em um só lugar.
          </p>
        </section>

        <section className="login-panel" aria-labelledby="login-heading">
          <div className="login-panel-content">
            <TervisBrand className="login-form-brand" />
            <h2 id="login-heading">
              {isDoctorLogin ? 'Acesso médico' : isAdminLogin ? 'Acesso administrativo' : 'Entre na sua conta'}
            </h2><br />
            <LoginForm
              onSubmit={onLogin}
              onRegister={onRegister}
              expectedRole={accessRole}
              showRegister={accessRole === 'PATIENT'}
            />
            <LoginButton
              className="login-role-button"
              type="button"
              onClick={() => setAccessRole(accessRole === 'PATIENT' ? 'DOCTOR' : 'PATIENT')}
            >
              {accessRole === 'PATIENT'
                ? <Stethoscope size={17} aria-hidden="true" />
                : <UserRound size={17} aria-hidden="true" />}
              {accessRole === 'PATIENT' ? 'Acesso para médicos' : 'Voltar para acesso de paciente'}
            </LoginButton>
            {!isAdminLogin && (
              <LoginButton
                className="login-role-button"
                type="button"
                onClick={() => setAccessRole('ADMIN')}
              >
                <ShieldCheck size={17} aria-hidden="true" />
                Acesso administrativo
              </LoginButton>
            )}
            <p className="login-terms">Ao continuar, você concorda com nossos termos de uso e política de privacidade.</p>
          </div>
        </section>
      </div>
    </main>
  )
}