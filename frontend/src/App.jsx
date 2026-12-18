import { BrowserRouter, Route, Routes } from 'react-router'

import { AuthProvider, RequireAuth } from './auth.jsx'
import Layout from './components/Layout.jsx'
import BackLink from './components/BackLink.jsx'
import { Kits, KitVersions, NewKit, NewKitVersion } from './admin/Kits.jsx'
import Users from './admin/Users.jsx'
import Verify from './admin/Verify.jsx'
import Account from './pages/Account.jsx'
import Home from './pages/Home.jsx'
import Login from './pages/Login.jsx'
import Outbox from './outbox/Outbox.jsx'
import RecordView from './pages/RecordView.jsx'
import Correct from './history/Correct.jsx'
import History from './history/History.jsx'
import NewTest from './newtest/NewTest.jsx'

const SUPERVISORS = ['SUPERVISOR', 'ADMIN']
const ADMINS = ['ADMIN']

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/login" element={<Login />} />
            <Route path="/" element={<RequireAuth><Home /></RequireAuth>} />
            <Route path="/account" element={<RequireAuth><Account /></RequireAuth>} />
            <Route path="/tests/new" element={<RequireAuth><NewTest /></RequireAuth>} />
            <Route path="/records/:id" element={<RequireAuth><RecordView /></RequireAuth>} />
            <Route path="/records/:id/correct" element={<RequireAuth><Correct /></RequireAuth>} />
            <Route path="/outbox" element={<RequireAuth><Outbox /></RequireAuth>} />
            <Route path="/history" element={<RequireAuth><History /></RequireAuth>} />
            <Route path="/verify" element={<RequireAuth roles={SUPERVISORS}><Verify /></RequireAuth>} />
            <Route path="/admin/users" element={<RequireAuth roles={ADMINS}><Users /></RequireAuth>} />
            <Route path="/admin/profiles" element={<RequireAuth roles={ADMINS}><Kits /></RequireAuth>} />
            <Route path="/admin/profiles/new" element={<RequireAuth roles={ADMINS}><NewKit /></RequireAuth>} />
            <Route path="/admin/profiles/:id" element={<RequireAuth roles={ADMINS}><KitVersions /></RequireAuth>} />
            <Route path="/admin/profiles/:id/new" element={<RequireAuth roles={ADMINS}><NewKitVersion /></RequireAuth>} />
            <Route path="*" element={<main className="page"><BackLink /><h1>Page not found</h1></main>} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  )
}
