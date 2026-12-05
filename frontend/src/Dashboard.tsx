import { useEffect, useState, type FormEvent } from 'react'
import type {
  ApiClient,
  AuthUser,
  Balance,
  CreatedInvitation,
  CreateExpenseInput,
  Expense,
  ExpenseSplitType,
  GroupActivity,
  GroupBudget,
  Group,
  GroupMember,
  Invitation,
  RecurrenceFrequency,
  RecurringExpense,
  Settlement,
} from './api'

type DashboardProps = {
  api: ApiClient
  user: AuthUser
  isDarkMode: boolean
  onToggleTheme: () => void
  onSignOut: () => void
}

type DashboardTab =
  | 'overview'
  | 'reminders'
  | 'expenses'
  | 'budgets'
  | 'activity'
  | 'reports'
  | 'balances'
  | 'settlements'
  | 'invitations'

type GroupData = {
  members: GroupMember[]
  expenses: Expense[]
  budgets: GroupBudget[]
  activities: GroupActivity[]
  recurringExpenses: RecurringExpense[]
  balances: Balance[]
  settlements: Settlement[]
  invitations: Invitation[]
}

type LoadedGroupData = {
  groupId: number
  reloadKey: number
  data: GroupData
}

type FailedGroupLoad = {
  groupId: number
  reloadKey: number
}

type ActionRunner = <T>(
  action: () => Promise<T>,
  successMessage?: string,
  options?: { reloadGroup?: boolean; reloadGroups?: boolean },
) => Promise<T | undefined>

const tabs: { id: DashboardTab; label: string; icon: string }[] = [
  { id: 'overview', label: 'Overview', icon: '◫' },
  { id: 'reminders', label: 'Reminders', icon: '◷' },
  { id: 'expenses', label: 'Expenses', icon: '↗' },
  { id: 'budgets', label: 'Budgets', icon: '◉' },
  { id: 'activity', label: 'Activity', icon: '↻' },
  { id: 'reports', label: 'Reports', icon: '▤' },
  { id: 'balances', label: 'Balances', icon: '◎' },
  { id: 'settlements', label: 'Settlements', icon: '⇄' },
  { id: 'invitations', label: 'Invitations', icon: '✳' },
]

function getErrorMessage(reason: unknown) {
  return reason instanceof Error ? reason.message : 'Something went wrong. Please try again.'
}

function formatMoney(value: number, currency: string) {
  try {
    return new Intl.NumberFormat(undefined, {
      style: 'currency',
      currency,
      minimumFractionDigits: 2,
      maximumFractionDigits: 2,
    }).format(value)
  } catch {
    return `${currency} ${value.toFixed(2)}`
  }
}

function moneyUnits(value: number) {
  return BigInt(value.toFixed(4).replace('.', ''))
}

function formatDate(value: string) {
  return new Date(value).toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  })
}

function formatDateOnly(value: string) {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, month - 1, day).toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  })
}

function memberLabel(userId: number, user: AuthUser, members: GroupMember[]) {
  if (userId === user.id) return `${user.displayName} (you)`
  return members.some((member) => member.userId === userId)
    ? `Member #${userId}`
    : `Former member #${userId}`
}

function initials(name: string) {
  return name
    .trim()
    .split(/\s+/)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase() ?? '')
    .join('')
}

function getInvitationTokenFromHash() {
  return new URLSearchParams(window.location.hash.slice(1)).get('invite') ?? ''
}

export function Dashboard({ api, user, isDarkMode, onToggleTheme, onSignOut }: DashboardProps) {
  const [groups, setGroups] = useState<Group[]>([])
  const [selectedGroupId, setSelectedGroupId] = useState<number | null>(null)
  const [loadedGroupData, setLoadedGroupData] = useState<LoadedGroupData | null>(null)
  const [failedGroupLoad, setFailedGroupLoad] = useState<FailedGroupLoad | null>(null)
  const [tab, setTab] = useState<DashboardTab>(() =>
    getInvitationTokenFromHash() ? 'invitations' : 'overview',
  )
  const [today] = useState(() => new Date().toISOString().slice(0, 10))
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [isLoadingGroups, setIsLoadingGroups] = useState(true)
  const [groupsLoadFailed, setGroupsLoadFailed] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [reloadGroups, setReloadGroups] = useState(0)
  const [reloadGroup, setReloadGroup] = useState(0)
  const [showGroupForm, setShowGroupForm] = useState(false)
  const [groupName, setGroupName] = useState('')
  const [groupDescription, setGroupDescription] = useState('')
  const [recentInvitation, setRecentInvitation] = useState<{
    groupId: number
    invitation: CreatedInvitation
  } | null>(null)

  const activeGroup = groups.find((group) => group.id === selectedGroupId) ?? null
  const groupData =
    loadedGroupData?.groupId === selectedGroupId &&
    loadedGroupData.reloadKey === reloadGroup
      ? loadedGroupData.data
      : null
  const groupLoadFailed =
    failedGroupLoad?.groupId === selectedGroupId &&
    failedGroupLoad.reloadKey === reloadGroup
  const isLoadingGroup = selectedGroupId !== null && groupData === null && !groupLoadFailed
  const reminderCount = groupData
    ? groupData.recurringExpenses.filter((schedule) => schedule.nextDueDate <= today).length +
      groupData.settlements.filter(
        (settlement) =>
          settlement.status === 'PENDING' &&
          (settlement.fromUserId === user.id || settlement.toUserId === user.id),
      ).length
    : 0
  const userMembership = groupData?.members.find((member) => member.userId === user.id)
  const canManageInvitations =
    userMembership?.status === 'ACTIVE' &&
    (userMembership.role === 'OWNER' || userMembership.role === 'ADMIN')

  useEffect(() => {
    let cancelled = false
    api.listGroups()
      .then((result) => {
        if (cancelled) return
        setGroups(result)
        setGroupsLoadFailed(false)
        setSelectedGroupId((current) =>
          current !== null && result.some((group) => group.id === current)
            ? current
            : result[0]?.id ?? null,
        )
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(getErrorMessage(reason))
          setGroupsLoadFailed(true)
        }
      })
      .finally(() => {
        if (!cancelled) setIsLoadingGroups(false)
      })
    return () => {
      cancelled = true
    }
  }, [api, reloadGroups])

  useEffect(() => {
    if (selectedGroupId === null) return

    let cancelled = false
    const loadingGroupId = selectedGroupId
    const loadingReloadKey = reloadGroup
    const load = async () => {
      try {
        const members = await api.getMembers(loadingGroupId)
        const currentMembership = members.find((member) => member.userId === user.id)
        const manager =
          currentMembership?.status === 'ACTIVE' &&
          (currentMembership.role === 'OWNER' || currentMembership.role === 'ADMIN')
        const [expenses, recurringExpenses, balances, settlements, invitations, budgets, activities] = await Promise.all([
          api.listExpenses(loadingGroupId),
          api.listRecurringExpenses(loadingGroupId),
          api.getBalances(loadingGroupId),
          api.listSettlements(loadingGroupId),
          manager ? api.listInvitations(loadingGroupId) : Promise.resolve([]),
          api.listBudgets(loadingGroupId),
          api.listActivities(loadingGroupId),
        ])
        if (!cancelled) {
          setLoadedGroupData({
            groupId: loadingGroupId,
            reloadKey: loadingReloadKey,
            data: { members, expenses, recurringExpenses, balances, settlements, invitations, budgets, activities },
          })
          setFailedGroupLoad(null)
        }
      } catch (reason) {
        if (!cancelled) {
          setError(getErrorMessage(reason))
          setFailedGroupLoad({
            groupId: loadingGroupId,
            reloadKey: loadingReloadKey,
          })
        }
      }
    }
    void load()
    return () => {
      cancelled = true
    }
  }, [api, selectedGroupId, user.id, reloadGroup])

  const runAction: ActionRunner = async (action, successMessage, options) => {
    setError('')
    setNotice('')
    setIsSaving(true)
    try {
      const result = await action()
      if (successMessage) setNotice(successMessage)
      if (options?.reloadGroup !== false) setReloadGroup((current) => current + 1)
      if (options?.reloadGroups) setReloadGroups((current) => current + 1)
      return result
    } catch (reason) {
      setError(getErrorMessage(reason))
      return undefined
    } finally {
      setIsSaving(false)
    }
  }

  const createGroup = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError('')
    setIsSaving(true)
    try {
      const created = await api.createGroup(groupName.trim(), groupDescription.trim())
      setGroups((current) => [created, ...current])
      setGroupsLoadFailed(false)
      setSelectedGroupId(created.id)
      setGroupName('')
      setGroupDescription('')
      setShowGroupForm(false)
      setNotice('Your new group is ready.')
    } catch (reason) {
      setError(getErrorMessage(reason))
    } finally {
      setIsSaving(false)
    }
  }

  const acceptInvitationAndOpenGroup = (groupId: number) => {
    setSelectedGroupId(groupId)
    setTab('overview')
    setReloadGroups((current) => current + 1)
  }

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="/" aria-label="FairSplit home">
          <span className="brand-mark">f</span>
          <span>FairSplit</span>
        </a>
        <div className="sidebar-section">
          <div className="section-heading">
            <span className="eyebrow">YOUR GROUPS</span>
            <button
              aria-label="Create a group"
              className="icon-button"
              disabled={isLoadingGroups || groupsLoadFailed}
              onClick={() => setShowGroupForm((value) => !value)}
              type="button"
            >
              +
            </button>
          </div>
          {isLoadingGroups ? (
            <p className="quiet-copy sidebar-loading">Loading groups…</p>
          ) : groups.length === 0 ? (
            <p className="quiet-copy sidebar-loading">Your shared plans start here.</p>
          ) : (
            <nav aria-label="Groups" className="group-list">
              {groups.map((group) => (
                <button
                  className={`group-link ${group.id === selectedGroupId ? 'active' : ''}`}
                  key={group.id}
                  onClick={() => {
                    setSelectedGroupId(group.id)
                    setTab('overview')
                    setError('')
                    setNotice('')
                  }}
                  type="button"
                >
                  <span className="group-monogram">{initials(group.name)}</span>
                  <span className="group-link-name">{group.name}</span>
                  {group.id === selectedGroupId && <span className="active-dot" />}
                </button>
              ))}
            </nav>
          )}

          {showGroupForm && (
            <form className="sidebar-create-form" onSubmit={createGroup}>
              <label>
                <span>Group name</span>
                <input
                  autoFocus
                  maxLength={120}
                  onChange={(event) => setGroupName(event.target.value)}
                  placeholder="Summer trip"
                  required
                  value={groupName}
                />
              </label>
              <label>
                <span>Description <small>optional</small></span>
                <input
                  maxLength={500}
                  onChange={(event) => setGroupDescription(event.target.value)}
                  placeholder="A little context"
                  value={groupDescription}
                />
              </label>
              <button className="button button-primary button-small" disabled={isSaving}>
                Create group
              </button>
            </form>
          )}
        </div>

        <div className="sidebar-bottom">
          <div className="account-chip">
            <span className="avatar">{initials(user.displayName)}</span>
            <span className="account-copy">
              <strong>{user.displayName}</strong>
              <small>{user.email}</small>
            </span>
            <button
              aria-label="Sign out"
              className="icon-button signout-button"
              onClick={onSignOut}
              title="Sign out"
              type="button"
            >
              ↗
            </button>
          </div>
          <p className="privacy-note">Your sign-in is cleared when you close or refresh this tab.</p>
        </div>
      </aside>

      <main className="main-content">
        <header className="topbar">
          <div className="breadcrumb">
            <span>Workspace</span>
            <span className="breadcrumb-divider">/</span>
            <strong>{activeGroup?.name ?? 'Your groups'}</strong>
          </div>
          <div className="topbar-right">
            <span className="connection-indicator">
              <span />
              Connected
            </span>
            <button
              aria-label={`Switch to ${isDarkMode ? 'light' : 'dark'} mode`}
              aria-pressed={isDarkMode}
              className="theme-toggle"
              onClick={onToggleTheme}
              title={`Switch to ${isDarkMode ? 'light' : 'dark'} mode`}
              type="button"
            >
              <span aria-hidden="true">{isDarkMode ? '☀' : '☾'}</span>
              <span className="theme-toggle-label">{isDarkMode ? 'Light mode' : 'Dark mode'}</span>
            </button>
            <span className="topbar-avatar">{initials(user.displayName)}</span>
            <button
              aria-label="Sign out"
              className="topbar-signout"
              onClick={onSignOut}
              title="Sign out"
              type="button"
            >
              ↗
            </button>
          </div>
        </header>

        <div className="page-container">
          <section className="welcome-row">
            <div>
              <span className="eyebrow">FAIRSPLIT WORKSPACE</span>
              <h1>{activeGroup ? activeGroup.name : 'Shared plans, sorted.'}</h1>
              <p>
                {activeGroup?.description ||
                  'A clearer view of what your group shares, spends, and settles.'}
              </p>
            </div>
            {activeGroup && (
              <div className="member-stack" aria-label={`${groupData?.members.length ?? 0} members`}>
                {groupData?.members.slice(0, 4).map((member, index) => (
                  <span
                    className={`stack-avatar stack-${index + 1}`}
                    key={member.userId}
                    title={memberLabel(member.userId, user, groupData.members)}
                  >
                    {member.userId === user.id
                      ? initials(user.displayName)
                      : String(member.userId).slice(-2)}
                  </span>
                ))}
                {groupData && groupData.members.length > 4 && (
                  <span className="stack-count">+{groupData.members.length - 4}</span>
                )}
              </div>
            )}
          </section>

          {(error || notice) && (
            <div
              className={error ? 'notice notice-error' : 'notice notice-success'}
              role={error ? 'alert' : 'status'}
            >
              <span>{error || notice}</span>
              <button
                aria-label="Dismiss message"
                className="notice-dismiss"
                onClick={() => {
                  setError('')
                  setNotice('')
                }}
                type="button"
              >
                ×
              </button>
            </div>
          )}

          <nav aria-label="Group sections" className="tabs">
            {tabs.map((item) => (
              <button
                aria-current={tab === item.id ? 'page' : undefined}
                className={tab === item.id ? 'tab active' : 'tab'}
                key={item.id}
                onClick={() => setTab(item.id)}
                type="button"
              >
                <span className="tab-icon" aria-hidden="true">{item.icon}</span>
                {item.label}
                {item.id === 'reminders' && reminderCount > 0 && (
                  <span aria-label={`${reminderCount} reminders`} className="tab-badge">
                    {reminderCount}
                  </span>
                )}
              </button>
            ))}
          </nav>

          {isLoadingGroups && selectedGroupId === null ? (
            <div className="loading-card">
              <span className="spinner" />
              <span>Loading your groups…</span>
            </div>
          ) : groupsLoadFailed && selectedGroupId === null ? (
            <div className="loading-card" role="status">
              <span>Unable to load your groups.</span>
              <button
                className="button button-soft button-small"
                onClick={() => {
                  setError('')
                  setGroupsLoadFailed(false)
                  setIsLoadingGroups(true)
                  setReloadGroups((current) => current + 1)
                }}
                type="button"
              >
                Try again
              </button>
            </div>
          ) : isLoadingGroup && selectedGroupId !== null ? (
            <div className="loading-card">
              <span className="spinner" />
              <span>Gathering your group’s numbers…</span>
            </div>
          ) : groupLoadFailed ? (
            <div className="loading-card" role="status">
              <span>Unable to load this group.</span>
              <button
                className="button button-soft button-small"
                onClick={() => {
                  setError('')
                  setReloadGroup((current) => current + 1)
                }}
                type="button"
              >
                Try again
              </button>
            </div>
          ) : tab === 'invitations' ? (
            <InvitationsPanel
              api={api}
              canManage={Boolean(canManageInvitations)}
              groupData={groupData}
              groupId={selectedGroupId}
              isSaving={isSaving}
              onAction={runAction}
              createdInvitation={
                recentInvitation?.groupId === selectedGroupId
                  ? recentInvitation.invitation
                  : null
              }
              onInvitationCreated={(groupId, invitation) =>
                setRecentInvitation({ groupId, invitation })
              }
              onJoined={acceptInvitationAndOpenGroup}
            />
          ) : selectedGroupId === null || !groupData ? (
            <EmptyGroups
              isSaving={isSaving}
              onCreateGroup={() => setShowGroupForm(true)}
            />
          ) : tab === 'overview' ? (
            <OverviewPanel
              api={api}
              data={groupData}
              group={activeGroup}
              groupId={selectedGroupId}
              isSaving={isSaving}
              onAction={runAction}
              user={user}
            />
          ) : tab === 'reminders' ? (
            <RemindersPanel
              api={api}
              data={groupData}
              groupId={selectedGroupId}
              isSaving={isSaving}
              onAction={runAction}
              today={today}
              user={user}
            />
          ) : tab === 'budgets' ? (
            <BudgetsPanel
              api={api}
              data={groupData}
              groupId={selectedGroupId}
              isSaving={isSaving}
              onAction={runAction}
              today={today}
              user={user}
            />
          ) : tab === 'activity' ? (
            <ActivityPanel data={groupData} user={user} />
          ) : tab === 'expenses' ? (
            <ExpensesPanel
              api={api}
              data={groupData}
              groupId={selectedGroupId}
              isSaving={isSaving}
              onAction={runAction}
              today={today}
              user={user}
            />
          ) : tab === 'reports' ? (
            <ReportsPanel data={groupData} groupName={activeGroup?.name ?? 'group'} />
          ) : tab === 'balances' ? (
            <BalancesPanel data={groupData} user={user} />
          ) : (
            <SettlementsPanel
              api={api}
              data={groupData}
              groupId={selectedGroupId}
              isSaving={isSaving}
              onAction={runAction}
              user={user}
            />
          )}
        </div>
      </main>
    </div>
  )
}

function EmptyGroups({
  isSaving,
  onCreateGroup,
}: {
  isSaving: boolean
  onCreateGroup: () => void
}) {
  return (
    <section className="empty-groups">
      <div className="empty-illustration" aria-hidden="true">
        <span className="empty-orbit" />
        <span className="empty-card empty-card-back">☼</span>
        <span className="empty-card empty-card-front">+</span>
      </div>
      <span className="eyebrow">MAKE IT A GROUP THING</span>
      <h2>No groups yet</h2>
      <p>Create a group to keep shared expenses and balances in one place.</p>
      <button
        className="button button-primary"
        disabled={isSaving}
        onClick={onCreateGroup}
        type="button"
      >
        Create your first group <span aria-hidden="true">→</span>
      </button>
    </section>
  )
}

function OverviewPanel({
  api,
  data,
  group,
  groupId,
  isSaving,
  onAction,
  user,
}: {
  api: ApiClient
  data: GroupData
  group: Group | null
  groupId: number
  isSaving: boolean
  onAction: ActionRunner
  user: AuthUser
}) {
  const pendingSettlements = data.settlements.filter(
    (settlement) => settlement.status === 'PENDING',
  ).length
  const pendingInvitations = data.invitations.filter(
    (invitation) => invitation.status === 'PENDING',
  ).length
  const myBalances = data.balances.filter((balance) => balance.userId === user.id)
  const currentUserRole = data.members.find((member) => member.userId === user.id)?.role
  const canManageMembers = currentUserRole === 'OWNER' || currentUserRole === 'ADMIN'
  const canManageRoles = currentUserRole === 'OWNER'

  const updateRole = (member: GroupMember, role: 'ADMIN' | 'MEMBER') => {
    if (member.role === role) return
    void onAction(
      () => api.updateMemberRole(groupId, member.userId, role),
      `${memberLabel(member.userId, user, data.members)} is now ${role.toLowerCase()}.`,
    )
  }

  const removeMember = (member: GroupMember) => {
    if (!window.confirm(`Remove ${memberLabel(member.userId, user, data.members)} from this group?`)) {
      return
    }
    void onAction(
      () => api.removeMember(groupId, member.userId),
      `${memberLabel(member.userId, user, data.members)} was removed.`,
    )
  }

  const transferOwnership = (member: GroupMember) => {
    const newOwnerLabel = memberLabel(member.userId, user, data.members)
    if (!window.confirm(`Transfer group ownership to ${newOwnerLabel}? You will become an admin.`)) {
      return
    }
    void onAction(
      () => api.transferOwnership(groupId, member.userId),
      `Ownership transferred to ${newOwnerLabel}. You are now an admin.`,
    )
  }

  return (
    <div className="dashboard-stack">
      <div className="summary-grid">
        <SummaryCard
          label="Active members"
          value={String(data.members.length).padStart(2, '0')}
          detail="In this group"
          tone="mint"
          icon="◉"
        />
        <SummaryCard
          label="Recorded expenses"
          value={String(data.expenses.length).padStart(2, '0')}
          detail="Shared together"
          tone="peach"
          icon="↗"
        />
        <SummaryCard
          label="Pending settlements"
          value={String(pendingSettlements).padStart(2, '0')}
          detail="Waiting to be closed"
          tone="lavender"
          icon="⇄"
        />
        <SummaryCard
          label="Open invitations"
          value={String(pendingInvitations).padStart(2, '0')}
          detail="Ready to join"
          tone="yellow"
          icon="✳"
        />
      </div>

      <div className="overview-grid">
        <section className="content-card balance-card">
          <div className="card-heading">
            <div>
              <span className="eyebrow">YOUR SHARE</span>
              <h2>Your balances</h2>
            </div>
            <span className="card-icon">◎</span>
          </div>
          {myBalances.length === 0 ? (
            <p className="empty-inline">No balances to show yet. Add an expense to get started.</p>
          ) : (
            <div className="balance-list">
              {myBalances.map((balance) => (
                <div className="balance-row" key={`${balance.userId}-${balance.currency}`}>
                  <span className="currency-bubble">{balance.currency.slice(0, 1)}</span>
                  <span className="balance-currency">{balance.currency}</span>
                  <strong
                    className={
                      balance.netBalance > 0
                        ? 'balance-positive'
                        : balance.netBalance < 0
                          ? 'balance-negative'
                          : 'balance-zero'
                    }
                  >
                    {formatMoney(balance.netBalance, balance.currency)}
                  </strong>
                </div>
              ))}
            </div>
          )}
          <p className="card-footnote">
            Positive means you’re owed; negative means you owe the group.
          </p>
        </section>

        <section className="content-card members-card">
          <div className="card-heading">
            <div>
              <span className="eyebrow">THE CREW</span>
              <h2>Group members</h2>
            </div>
            <span className="member-count">{data.members.length}</span>
          </div>
          <div className="member-list">
            {data.members.map((member, index) => (
              <div className="member-row" key={member.userId}>
                <span className={`avatar member-avatar member-tone-${index % 4}`}>
                  {member.userId === user.id
                    ? initials(user.displayName)
                    : String(member.userId).slice(-2)}
                </span>
                <span className="member-copy">
                  <strong>{memberLabel(member.userId, user, data.members)}</strong>
                  <small>{member.role.toLowerCase()}</small>
                </span>
                {member.role === 'OWNER' && <span className="role-pill">Owner</span>}
                <div className="member-actions">
                  {canManageRoles && member.role !== 'OWNER' && (
                    <>
                      <select
                        aria-label={`Set ${memberLabel(member.userId, user, data.members)}'s role`}
                        className="member-role-select"
                        disabled={isSaving}
                        onChange={(event) => {
                          const role = event.target.value
                          if (role === 'ADMIN' || role === 'MEMBER') updateRole(member, role)
                        }}
                        value={member.role}
                      >
                        <option value="MEMBER">Member</option>
                        <option value="ADMIN">Admin</option>
                      </select>
                      <button
                        className="button button-soft button-small"
                        disabled={isSaving}
                        onClick={() => transferOwnership(member)}
                        type="button"
                      >
                        Transfer
                      </button>
                    </>
                  )}
                  {canManageMembers && member.role === 'MEMBER' && (
                    <button
                      className="button button-soft button-small"
                      disabled={isSaving}
                      onClick={() => removeMember(member)}
                      type="button"
                    >
                      Remove
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
          {currentUserRole !== 'OWNER' && (
            <div className="member-management-footer">
              <p className="member-policy-note">
                Settle balances and resolve pending settlements before leaving.
              </p>
              <button
                className="button button-soft button-small"
                disabled={isSaving}
                onClick={() => {
                  if (window.confirm('Leave this group? You must have no outstanding balances or pending settlements.')) {
                    void onAction(
                      () => api.leaveGroup(groupId),
                      'You left the group.',
                      { reloadGroup: false, reloadGroups: true },
                    )
                  }
                }}
                type="button"
              >
                Leave group
              </button>
            </div>
          )}
          {group && <p className="card-footnote">Created {formatDate(group.createdAt)}</p>}
        </section>
      </div>

      <section className="content-card recent-card">
        <div className="card-heading">
          <div>
            <span className="eyebrow">THE LATEST</span>
            <h2>Recent expenses</h2>
          </div>
          <span className="card-subtle">{data.expenses.length} total</span>
        </div>
        {data.expenses.length === 0 ? (
          <p className="empty-inline">Your group’s expenses will show up here.</p>
        ) : (
          <div className="expense-list">
            {data.expenses.slice(0, 4).map((expense) => (
              <ExpenseRow
                expense={expense}
                key={expense.id}
                members={data.members}
                user={user}
              />
            ))}
          </div>
        )}
      </section>
    </div>
  )
}

function SummaryCard({
  label,
  value,
  detail,
  tone,
  icon,
}: {
  label: string
  value: string
  detail: string
  tone: string
  icon: string
}) {
  return (
    <article className={`summary-card summary-${tone}`}>
      <div className="summary-top">
        <span>{label}</span>
        <span className="summary-icon" aria-hidden="true">{icon}</span>
      </div>
      <strong>{value}</strong>
      <small>{detail}</small>
    </article>
  )
}

function RemindersPanel({
  api,
  data,
  groupId,
  isSaving,
  onAction,
  today,
  user,
}: {
  api: ApiClient
  data: GroupData
  groupId: number
  isSaving: boolean
  onAction: ActionRunner
  today: string
  user: AuthUser
}) {
  const dueSchedules = data.recurringExpenses.filter(
    (schedule) => schedule.nextDueDate <= today,
  )
  const pendingSettlements = data.settlements.filter(
    (settlement) =>
      settlement.status === 'PENDING' &&
      (settlement.fromUserId === user.id || settlement.toUserId === user.id),
  )

  return (
    <section className="content-card reminders-panel">
      <div className="card-heading">
        <div>
          <span className="eyebrow">NEEDS YOUR ATTENTION</span>
          <h2>Reminders</h2>
        </div>
        <span className="card-subtle">{dueSchedules.length + pendingSettlements.length} open</span>
      </div>
      {dueSchedules.length === 0 && pendingSettlements.length === 0 ? (
        <p className="empty-inline">
          You’re all caught up. Due recurring expenses and pending settlements involving you will
          appear here.
        </p>
      ) : (
        <div className="reminder-list">
          {dueSchedules.map((schedule) => (
            <article className="reminder-row" key={`recurring-${schedule.id}`}>
              <span aria-hidden="true" className="reminder-symbol">↻</span>
              <div className="reminder-copy">
                <strong>{schedule.description}</strong>
                <span>
                  {schedule.frequency.toLocaleLowerCase()} reminder · due{' '}
                  {formatDateOnly(schedule.nextDueDate)}
                </span>
                <small>{formatMoney(schedule.amount, schedule.currency)}</small>
              </div>
              <div className="reminder-actions">
                <button
                  className="button button-primary button-small"
                  disabled={isSaving}
                  onClick={() =>
                    void onAction(
                      () =>
                        api.confirmRecurringOccurrence(
                          groupId,
                          schedule.id,
                          schedule.nextDueDate,
                        ),
                      'Recurring expense added to the group.',
                    )
                  }
                  type="button"
                >
                  Confirm
                </button>
                <button
                  className="button button-soft button-small"
                  disabled={isSaving}
                  onClick={() =>
                    void onAction(
                      () =>
                        api.skipRecurringOccurrence(
                          groupId,
                          schedule.id,
                          schedule.nextDueDate,
                        ),
                      'Occurrence skipped.',
                    )
                  }
                  type="button"
                >
                  Skip
                </button>
              </div>
            </article>
          ))}
          {pendingSettlements.map((settlement) => {
            const isPayer = settlement.fromUserId === user.id
            const counterpartId = isPayer ? settlement.toUserId : settlement.fromUserId
            return (
              <article className="reminder-row" key={`settlement-${settlement.id}`}>
                <span aria-hidden="true" className="reminder-symbol">⇄</span>
                <div className="reminder-copy">
                  <strong>
                    {isPayer ? 'Payment to ' : 'Payment from '}
                    {memberLabel(counterpartId, user, data.members)}
                  </strong>
                  <span>{settlement.note || 'Pending settlement'} · recorded {formatDate(settlement.createdAt)}</span>
                  <small>{formatMoney(settlement.amount, settlement.currency)}</small>
                </div>
                <div className="reminder-actions">
                  <button
                    className="button button-primary button-small"
                    disabled={isSaving}
                    onClick={() =>
                      void onAction(
                        () => api.updateSettlement(groupId, settlement.id, 'complete'),
                        'Settlement marked complete.',
                      )
                    }
                    type="button"
                  >
                    Complete
                  </button>
                  <button
                    className="button button-soft button-small"
                    disabled={isSaving}
                    onClick={() =>
                      void onAction(
                        () => api.updateSettlement(groupId, settlement.id, 'cancel'),
                        'Settlement cancelled.',
                      )
                    }
                    type="button"
                  >
                    Cancel
                  </button>
                </div>
              </article>
            )
          })}
        </div>
      )}
      <p className="card-footnote">
        Reminders are based on this group’s current schedules and settlements. They clear when the
        item is confirmed, skipped, completed, or cancelled.
      </p>
    </section>
  )
}

function ActivityPanel({ data, user }: { data: GroupData; user: AuthUser }) {
  return (
    <section className="content-card activity-panel">
      <div className="card-heading">
        <div>
          <span className="eyebrow">GROUP TIMELINE</span>
          <h2>Recent activity</h2>
        </div>
        <span className="card-subtle">Latest {data.activities.length}</span>
      </div>
      {data.activities.length === 0 ? (
        <p className="empty-inline">Group actions will appear here as they happen.</p>
      ) : (
        <ol className="activity-list">
          {data.activities.map((activity) => (
            <li className="activity-item" key={activity.id}>
              <span aria-hidden="true" className="activity-marker">•</span>
              <div className="activity-copy">
                <div className="activity-heading">
                  <strong>{memberLabel(activity.actorUserId, user, data.members)}</strong>
                  <span>{activity.eventType.replaceAll('_', ' ').toLowerCase()}</span>
                </div>
                <p>{activity.summary}</p>
                <time dateTime={activity.createdAt}>
                  {new Date(activity.createdAt).toLocaleString(undefined, {
                    dateStyle: 'medium',
                    timeStyle: 'short',
                  })}
                </time>
              </div>
            </li>
          ))}
        </ol>
      )}
      <p className="card-footnote">
        The timeline shows the 100 most recent recorded group actions.
      </p>
    </section>
  )
}

function BudgetsPanel({
  api,
  data,
  groupId,
  isSaving,
  onAction,
  today,
  user,
}: {
  api: ApiClient
  data: GroupData
  groupId: number
  isSaving: boolean
  onAction: ActionRunner
  today: string
  user: AuthUser
}) {
  const [currency, setCurrency] = useState('USD')
  const [monthlyLimit, setMonthlyLimit] = useState('')
  const currentRole = data.members.find((member) => member.userId === user.id)?.role
  const canManage = currentRole === 'OWNER' || currentRole === 'ADMIN'
  const currentMonth = today.slice(0, 7)
  const spendingByCurrency = new Map<string, bigint>()

  for (const expense of data.expenses) {
    if (expense.expenseDate.startsWith(currentMonth)) {
      spendingByCurrency.set(
        expense.currency,
        (spendingByCurrency.get(expense.currency) ?? 0n) + moneyUnits(expense.amount),
      )
    }
  }

  const currencyCodes = Array.from(
    new Set([
      ...data.budgets.map((budget) => budget.currency),
      ...spendingByCurrency.keys(),
    ]),
  ).sort()

  const saveBudget = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    void onAction(
      () => api.upsertBudget(groupId, currency.trim(), monthlyLimit),
      'Monthly budget saved.',
    )
  }

  return (
    <section className="content-card budgets-panel">
      <div className="card-heading">
        <div>
          <span className="eyebrow">PLAN YOUR SPENDING</span>
          <h2>Monthly budgets</h2>
        </div>
        <span className="card-subtle">{new Date(`${currentMonth}-01T00:00:00`).toLocaleDateString(undefined, {
          month: 'long',
          year: 'numeric',
        })}</span>
      </div>
      <p className="budget-intro">
        Track this month’s expenses against a separate limit for each currency. Budgets are
        informational and won’t prevent expense entries.
      </p>
      {canManage && (
        <form className="budget-form" onSubmit={saveBudget}>
          <label>
            <span>Currency</span>
            <input
              aria-label="Budget currency"
              maxLength={3}
              onChange={(event) => setCurrency(event.target.value.toUpperCase())}
              placeholder="USD"
              required
              value={currency}
            />
          </label>
          <label>
            <span>Monthly limit</span>
            <input
              aria-label="Monthly budget limit"
              min="0.0001"
              onChange={(event) => setMonthlyLimit(event.target.value)}
              placeholder="e.g. 500"
              required
              step="0.0001"
              type="number"
              value={monthlyLimit}
            />
          </label>
          <button className="button button-primary button-small" disabled={isSaving} type="submit">
            Save budget
          </button>
        </form>
      )}
      {currencyCodes.length === 0 ? (
        <p className="empty-inline">No current-month spending or budgets yet.</p>
      ) : (
        <div className="budget-list">
          {currencyCodes.map((code) => {
            const budget = data.budgets.find((item) => item.currency === code)
            const spent = spendingByCurrency.get(code) ?? 0n
            const limit = budget ? moneyUnits(budget.monthlyLimit) : 0n
            const overBudget = budget !== undefined && spent > limit
            const progress = budget
              ? Math.min((Number(spent) / Number(limit)) * 100, 100)
              : 0
            return (
              <article
                className={`budget-card${overBudget ? ' budget-card-over' : ''}`}
                key={code}
              >
                <div className="budget-card-heading">
                  <div>
                    <strong>{code}</strong>
                    <span>{budget ? 'Monthly spending' : 'No budget set'}</span>
                  </div>
                  {budget && (
                    <strong className="budget-total">
                      {formatMoney(Number(spent) / 10000, code)}{' '}
                      <span>/ {formatMoney(budget.monthlyLimit, code)}</span>
                    </strong>
                  )}
                </div>
                {budget ? (
                  <>
                    <div
                      aria-label={`${code} budget ${Math.round(progress)}% used`}
                      className="budget-progress"
                      role="progressbar"
                      aria-valuemax={100}
                      aria-valuemin={0}
                      aria-valuenow={Math.round(progress)}
                    >
                      <span style={{ width: `${progress}%` }} />
                    </div>
                    <div className="budget-card-footer">
                      <span>
                        {overBudget
                          ? `${formatMoney(Number(spent - limit) / 10000, code)} over budget`
                          : `${formatMoney(Number(limit > spent ? limit - spent : 0n) / 10000, code)} remaining`}
                      </span>
                      {canManage && (
                        <div className="budget-actions">
                          <button
                            className="button button-soft button-small"
                            onClick={() => {
                              setCurrency(code)
                              setMonthlyLimit(String(budget.monthlyLimit))
                            }}
                            type="button"
                          >
                            Edit
                          </button>
                          <button
                            className="text-button"
                            disabled={isSaving}
                            onClick={() =>
                              void onAction(
                                () => api.deleteBudget(groupId, code),
                                'Monthly budget removed.',
                              )
                            }
                            type="button"
                          >
                            Remove
                          </button>
                        </div>
                      )}
                    </div>
                  </>
                ) : (
                  <p className="budget-no-limit">
                    {formatMoney(Number(spent) / 10000, code)} spent this month
                  </p>
                )}
              </article>
            )
          })}
        </div>
      )}
    </section>
  )
}

function ExpenseRow({
  canManage = false,
  expense,
  isSaving = false,
  members,
  onDelete,
  onEdit,
  user,
}: {
  canManage?: boolean
  expense: Expense
  isSaving?: boolean
  members: GroupMember[]
  onDelete?: () => void
  onEdit?: () => void
  user: AuthUser
}) {
  return (
    <div className="expense-row">
      <span className="expense-category-icon">{expense.category.slice(0, 1).toUpperCase()}</span>
      <span className="expense-main">
        <strong>{expense.description}</strong>
        <small>
          {expense.category} · paid by {memberLabel(expense.paidByUserId, user, members)}
        </small>
      </span>
      <span className="expense-date">{formatDate(expense.expenseDate)}</span>
      <strong className="expense-amount">{formatMoney(expense.amount, expense.currency)}</strong>
      {canManage && onEdit && onDelete && (
        <div className="expense-actions">
          <button
            className="button button-soft button-small"
            disabled={isSaving}
            onClick={onEdit}
            type="button"
          >
            Edit
          </button>
          <button
            className="text-button"
            disabled={isSaving}
            onClick={onDelete}
            type="button"
          >
            Delete
          </button>
        </div>
      )}
    </div>
  )
}

function ExpensesPanel({
  api,
  data,
  groupId,
  isSaving,
  onAction,
  today,
  user,
}: {
  api: ApiClient
  data: GroupData
  groupId: number
  isSaving: boolean
  onAction: ActionRunner
  today: string
  user: AuthUser
}) {
  const [description, setDescription] = useState('')
  const [category, setCategory] = useState('General')
  const [amount, setAmount] = useState('')
  const [currency, setCurrency] = useState('USD')
  const [splitType, setSplitType] = useState<ExpenseSplitType>('EQUAL')
  const [recurrenceFrequency, setRecurrenceFrequency] = useState<
    RecurrenceFrequency | 'NONE'
  >('NONE')
  const [recurrenceEndDate, setRecurrenceEndDate] = useState('')
  const [expenseDate, setExpenseDate] = useState(() => new Date().toISOString().slice(0, 10))
  const [payer, setPayer] = useState(() =>
    data.members.some((member) => member.userId === user.id)
      ? String(user.id)
      : String(data.members[0]?.userId ?? ''),
  )
  const [selectedMembers, setSelectedMembers] = useState<number[]>(() =>
    data.members.map((member) => member.userId),
  )
  const [shares, setShares] = useState<Record<number, string>>({})
  const [editingExpenseId, setEditingExpenseId] = useState<number | null>(null)
  const [editingRecurringExpenseId, setEditingRecurringExpenseId] = useState<number | null>(null)
  const [expenseSearch, setExpenseSearch] = useState('')
  const [categoryFilter, setCategoryFilter] = useState('')
  const [payerFilter, setPayerFilter] = useState('')
  const [fromDateFilter, setFromDateFilter] = useState('')
  const [toDateFilter, setToDateFilter] = useState('')
  const currentUserRole = data.members.find((member) => member.userId === user.id)?.role
  const isGroupManager = currentUserRole === 'OWNER' || currentUserRole === 'ADMIN'
  const editingExpense = data.expenses.find((expense) => expense.id === editingExpenseId)
  const editingSchedule = data.recurringExpenses.find(
    (schedule) => schedule.id === editingRecurringExpenseId,
  )
  const editorPayerId = editingExpense?.paidByUserId ?? editingSchedule?.paidByUserId
  const categories = Array.from(new Set(data.expenses.map((expense) => expense.category)))
    .sort((categoryA, categoryB) => categoryA.localeCompare(categoryB))
  const payers = Array.from(new Set(data.expenses.map((expense) => expense.paidByUserId)))
    .sort((userIdA, userIdB) => userIdA - userIdB)
  const dateRangeValid =
    !fromDateFilter || !toDateFilter || fromDateFilter <= toDateFilter
  const normalizedSearch = expenseSearch.trim().toLocaleLowerCase()
  const filteredExpenses = data.expenses.filter((expense) => {
    if (!dateRangeValid) return false
    if (categoryFilter && expense.category !== categoryFilter) return false
    if (payerFilter && String(expense.paidByUserId) !== payerFilter) return false
    if (fromDateFilter && expense.expenseDate < fromDateFilter) return false
    if (toDateFilter && expense.expenseDate > toDateFilter) return false
    if (!normalizedSearch) return true

    const searchableText = [
      expense.description,
      expense.category,
      expense.currency,
      String(expense.paidByUserId),
      memberLabel(expense.paidByUserId, user, data.members),
      String(expense.amount),
      expense.amount.toFixed(2),
    ].join(' ').toLocaleLowerCase()
    return searchableText.includes(normalizedSearch)
  })
  const hasExpenseFilters = Boolean(
    expenseSearch || categoryFilter || payerFilter || fromDateFilter || toDateFilter,
  )
  const activeMemberIds = new Set(data.members.map((member) => member.userId))
  const formerParticipantIds = Array.from(new Set([
    ...(editingExpense?.splits.map((split) => split.userId) ?? []),
    ...(editingSchedule?.participants.map((participant) => participant.userId) ?? []),
  ])).filter((userId) => !activeMemberIds.has(userId))

  const resetForm = () => {
    setEditingExpenseId(null)
    setEditingRecurringExpenseId(null)
    setDescription('')
    setCategory('General')
    setAmount('')
    setCurrency('USD')
    setSplitType('EQUAL')
    setRecurrenceFrequency('NONE')
    setRecurrenceEndDate('')
    setExpenseDate(new Date().toISOString().slice(0, 10))
    setPayer(
      data.members.some((member) => member.userId === user.id)
        ? String(user.id)
        : String(data.members[0]?.userId ?? ''),
    )
    setSelectedMembers(data.members.map((member) => member.userId))
    setShares({})
  }

  const startEditing = (expense: Expense) => {
    setEditingExpenseId(expense.id)
    setEditingRecurringExpenseId(null)
    setDescription(expense.description)
    setCategory(expense.category)
    setAmount(String(expense.amount))
    setCurrency(expense.currency)
    setSplitType(expense.splitType)
    setExpenseDate(expense.expenseDate)
    setPayer(String(expense.paidByUserId))
    setSelectedMembers(expense.splits.map((split) => split.userId))
    const existingShares: Record<number, string> = {}
    for (const split of expense.splits) {
      existingShares[split.userId] = String(
        expense.splitType === 'CUSTOM' ? split.amount : split.percentage ?? '',
      )
    }
    setShares(existingShares)
  }

  const startEditingSchedule = (schedule: RecurringExpense) => {
    setEditingExpenseId(null)
    setEditingRecurringExpenseId(schedule.id)
    setDescription(schedule.description)
    setCategory(schedule.category)
    setAmount(String(schedule.amount))
    setCurrency(schedule.currency)
    setSplitType(schedule.splitType)
    setExpenseDate(schedule.startDate)
    setPayer(String(schedule.paidByUserId))
    setSelectedMembers(schedule.participants.map((participant) => participant.userId))
    setRecurrenceFrequency(schedule.frequency)
    setRecurrenceEndDate(schedule.endDate ?? '')
    const existingShares: Record<number, string> = {}
    for (const participant of schedule.participants) {
      existingShares[participant.userId] = String(
        schedule.splitType === 'CUSTOM'
          ? participant.amount
          : participant.percentage ?? '',
      )
    }
    setShares(existingShares)
  }

  const deleteExpense = (expense: Expense) => {
    if (!window.confirm(`Delete "${expense.description}"? Its amounts will be removed from balances.`)) {
      return
    }
    void onAction(
      () => api.deleteExpense(groupId, expense.id),
      'Expense deleted. Group balances have been updated.',
    )
  }

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const participants = selectedMembers.map((userId) => {
      if (splitType === 'CUSTOM') return { userId, shareAmount: shares[userId] ?? '' }
      if (splitType === 'PERCENTAGE') return { userId, sharePercentage: shares[userId] ?? '' }
      return { userId }
    })
    const input: CreateExpenseInput = {
      paidByUserId: Number(payer),
      description: description.trim(),
      category: category.trim(),
      amount,
      currency: currency.toUpperCase(),
      splitType,
      expenseDate,
      participants,
    }
    let saved: Expense | RecurringExpense | undefined
    if (editingRecurringExpenseId !== null) {
      saved = await onAction(
        () =>
          api.updateRecurringExpense(groupId, editingRecurringExpenseId, {
            template: input,
            frequency: recurrenceFrequency as RecurrenceFrequency,
            endDate: recurrenceEndDate || null,
          }),
        'Recurring expense schedule updated. Its next due date is unchanged.',
      )
    } else if (editingExpenseId !== null) {
      saved = await onAction(
        () => api.updateExpense(groupId, editingExpenseId, input),
        'Expense updated.',
      )
    } else if (recurrenceFrequency !== 'NONE') {
      saved = await onAction(
        () =>
          api.createRecurringExpense(groupId, {
            template: input,
            frequency: recurrenceFrequency,
            endDate: recurrenceEndDate || null,
          }),
        'Recurring expense reminder created. Confirm each occurrence when it is due.',
      )
    } else {
      saved = await onAction(
        () => api.createExpense(groupId, input),
        'Expense added to the group.',
      )
    }
    if (saved) resetForm()
  }

  const renderParticipantOption = (userId: number, label: string) => {
    const checked = selectedMembers.includes(userId)
    return (
      <div className="participant-option" key={userId}>
        <label className="checkbox-label">
          <input
            checked={checked}
            onChange={() =>
              setSelectedMembers((current) =>
                checked
                  ? current.filter((id) => id !== userId)
                  : [...current, userId],
              )
            }
            type="checkbox"
          />
          <span>{label}</span>
        </label>
        {checked && splitType !== 'EQUAL' && (
          <input
            aria-label={
              splitType === 'CUSTOM'
                ? `Share amount for ${label}`
                : `Share percentage for ${label}`
            }
            max={splitType === 'PERCENTAGE' ? 100 : undefined}
            min="0"
            onChange={(event) =>
              setShares((current) => ({ ...current, [userId]: event.target.value }))
            }
            placeholder={splitType === 'CUSTOM' ? 'Amount' : '%'}
            required
            step={splitType === 'CUSTOM' ? '0.0001' : '0.000001'}
            type="number"
            value={shares[userId] ?? ''}
          />
        )}
      </div>
    )
  }

  return (
    <div className="panel-layout">
      <section className="content-card panel-main">
        <div className="card-heading">
          <div>
            <span className="eyebrow">SHARED SPENDING</span>
            <h2>Expenses</h2>
          </div>
          <span className="card-subtle">
            {filteredExpenses.length} of {data.expenses.length} shown
          </span>
        </div>
        {data.recurringExpenses.length > 0 && (
          <section aria-label="Scheduled expenses" className="recurring-expenses">
            <h3>Scheduled expenses</h3>
            <div className="recurring-expense-list">
              {data.recurringExpenses.map((schedule) => {
                const due = schedule.nextDueDate <= today
                const canCancel =
                  isGroupManager || schedule.createdByUserId === user.id
                const cancelSchedule = () => {
                  if (!window.confirm(`Cancel the "${schedule.description}" schedule?`)) return
                  void onAction(
                    () => api.cancelRecurringExpense(groupId, schedule.id),
                    'Recurring expense schedule cancelled.',
                  )
                }
                return (
                  <article className="recurring-expense-row" key={schedule.id}>
                    <div className="recurring-expense-copy">
                      <strong>{schedule.description}</strong>
                      <span>
                        {formatMoney(schedule.amount, schedule.currency)} ·{' '}
                        {schedule.frequency.toLocaleLowerCase()} · next {formatDateOnly(schedule.nextDueDate)}
                      </span>
                    </div>
                    <div className="recurring-expense-actions">
                      {due && (
                        <>
                          <button
                            className="button button-primary button-small"
                            disabled={isSaving}
                            onClick={() =>
                              void onAction(
                                () =>
                                  api.confirmRecurringOccurrence(
                                    groupId,
                                    schedule.id,
                                    schedule.nextDueDate,
                                  ),
                                'Recurring expense added to the group.',
                              )
                            }
                            type="button"
                          >
                            Confirm
                          </button>
                          <button
                            className="button button-soft button-small"
                            disabled={isSaving}
                            onClick={() =>
                              void onAction(
                                () =>
                                  api.skipRecurringOccurrence(
                                    groupId,
                                    schedule.id,
                                    schedule.nextDueDate,
                                  ),
                                'Occurrence skipped.',
                              )
                            }
                            type="button"
                          >
                            Skip
                          </button>
                        </>
                      )}
                      {canCancel && (
                        <>
                          <button
                            className="button button-soft button-small"
                            disabled={isSaving}
                            onClick={() => startEditingSchedule(schedule)}
                            type="button"
                          >
                            Edit
                          </button>
                          <button
                            className="button button-soft button-small"
                            disabled={isSaving}
                            onClick={cancelSchedule}
                            type="button"
                          >
                            Cancel schedule
                          </button>
                        </>
                      )}
                    </div>
                  </article>
                )
              })}
            </div>
          </section>
        )}
        {data.expenses.length > 0 && (
          <div className="expense-filters">
            <label className="expense-filter expense-filter-search">
              <span>Search expenses</span>
              <input
                aria-label="Search expenses"
                onChange={(event) => setExpenseSearch(event.target.value)}
                placeholder="Description, category, payer…"
                type="search"
                value={expenseSearch}
              />
            </label>
            <label className="expense-filter">
              <span>Category</span>
              <select
                aria-label="Filter by category"
                onChange={(event) => setCategoryFilter(event.target.value)}
                value={categoryFilter}
              >
                <option value="">All categories</option>
                {categories.map((expenseCategory) => (
                  <option key={expenseCategory} value={expenseCategory}>
                    {expenseCategory}
                  </option>
                ))}
              </select>
            </label>
            <label className="expense-filter">
              <span>Payer</span>
              <select
                aria-label="Filter by payer"
                onChange={(event) => setPayerFilter(event.target.value)}
                value={payerFilter}
              >
                <option value="">All payers</option>
                {payers.map((userId) => (
                  <option key={userId} value={userId}>
                    {memberLabel(userId, user, data.members)}
                  </option>
                ))}
              </select>
            </label>
            <label className="expense-filter">
              <span>From</span>
              <input
                aria-label="Filter expenses from date"
                onChange={(event) => setFromDateFilter(event.target.value)}
                type="date"
                value={fromDateFilter}
              />
            </label>
            <label className="expense-filter">
              <span>To</span>
              <input
                aria-label="Filter expenses through date"
                onChange={(event) => setToDateFilter(event.target.value)}
                type="date"
                value={toDateFilter}
              />
            </label>
            {hasExpenseFilters && (
              <button
                className="button button-soft button-small expense-filter-clear"
                onClick={() => {
                  setExpenseSearch('')
                  setCategoryFilter('')
                  setPayerFilter('')
                  setFromDateFilter('')
                  setToDateFilter('')
                }}
                type="button"
              >
                Clear filters
              </button>
            )}
          </div>
        )}
        {data.expenses.length === 0 ? (
          <p className="empty-inline">No expenses here yet. Add the first one.</p>
        ) : !dateRangeValid ? (
          <p className="empty-inline" role="alert">
            The start date must be on or before the end date.
          </p>
        ) : filteredExpenses.length === 0 ? (
          <p className="empty-inline">No expenses match these filters.</p>
        ) : (
          <div className="expense-list">
            {filteredExpenses.map((expense) => (
              <ExpenseRow
                canManage={
                  isGroupManager || expense.createdByUserId === user.id
                }
                expense={expense}
                isSaving={isSaving}
                key={expense.id}
                members={data.members}
                onDelete={() => deleteExpense(expense)}
                onEdit={() => startEditing(expense)}
                user={user}
              />
            ))}
          </div>
        )}
      </section>

      <section className="content-card panel-form-card">
        <div className="card-heading">
          <div>
            <span className="eyebrow">
              {editingExpense || editingSchedule ? 'UPDATE THE TAB' : 'ADD TO THE TAB'}
            </span>
            <h2>
              {editingSchedule
                ? 'Edit scheduled expense'
                : editingExpense
                  ? 'Edit expense'
                  : 'New expense'}
            </h2>
          </div>
          <span className="card-icon">＋</span>
        </div>
        <form className="stacked-form" onSubmit={submit}>
          <label>
            <span>Description</span>
            <input
              maxLength={255}
              onChange={(event) => setDescription(event.target.value)}
              placeholder="Dinner after the show"
              required
              value={description}
            />
          </label>
          <div className="form-grid">
            <label>
              <span>Amount</span>
              <input
                min="0.0001"
                onChange={(event) => setAmount(event.target.value)}
                placeholder="0.00"
                required
                step="0.0001"
                type="number"
                value={amount}
              />
            </label>
            <label>
              <span>Currency</span>
              <input
                maxLength={3}
                minLength={3}
                onChange={(event) => setCurrency(event.target.value.toUpperCase())}
                required
                value={currency}
              />
            </label>
          </div>
          <div className="form-grid">
            <label>
              <span>Category</span>
              <input
                maxLength={60}
                onChange={(event) => setCategory(event.target.value)}
                required
                value={category}
              />
            </label>
            <label>
              <span>{editingSchedule ? 'Schedule start date' : 'Date'}</span>
              <input
                disabled={editingSchedule !== undefined}
                onChange={(event) => setExpenseDate(event.target.value)}
                required
                type="date"
                value={expenseDate}
              />
            </label>
          </div>
          {editingSchedule && (
            <p className="form-hint">
              The current next due date is preserved. Changes apply to the next occurrence.
            </p>
          )}
          <label>
            <span>Paid by</span>
            <select onChange={(event) => setPayer(event.target.value)} value={payer}>
              {editorPayerId !== undefined && !activeMemberIds.has(editorPayerId) && (
                <option value={editorPayerId}>
                  {memberLabel(editorPayerId, user, data.members)}
                </option>
              )}
              {data.members.map((member) => (
                <option key={member.userId} value={member.userId}>
                  {memberLabel(member.userId, user, data.members)}
                </option>
              ))}
            </select>
          </label>
          <label>
            <span>Split method</span>
            <select
              onChange={(event) => {
                setSplitType(event.target.value as ExpenseSplitType)
                setShares({})
              }}
              value={splitType}
            >
              <option value="EQUAL">Split equally</option>
              <option value="CUSTOM">Custom amounts</option>
              <option value="PERCENTAGE">By percentage</option>
            </select>
          </label>
          {!editingExpense && (
            <>
              <label>
                <span>Repeat</span>
                <select
                  onChange={(event) =>
                    setRecurrenceFrequency(event.target.value as RecurrenceFrequency | 'NONE')
                  }
                  value={recurrenceFrequency}
                >
                  <option disabled={editingSchedule !== undefined} value="NONE">
                    Does not repeat
                  </option>
                  <option value="WEEKLY">Weekly reminder</option>
                  <option value="MONTHLY">Monthly reminder</option>
                </select>
              </label>
              {recurrenceFrequency !== 'NONE' && (
                <>
                  <label>
                    <span>End date (optional)</span>
                    <input
                      min={(editingSchedule?.nextDueDate ?? expenseDate) || undefined}
                      onChange={(event) => setRecurrenceEndDate(event.target.value)}
                      type="date"
                      value={recurrenceEndDate}
                    />
                  </label>
                  <p className="form-hint">
                    {editingSchedule
                      ? 'A member must confirm each due occurrence before it is added to expenses or balances.'
                      : 'This creates reminders only. A member must confirm each due occurrence before it is added to expenses or balances.'}
                  </p>
                </>
              )}
            </>
          )}
          <fieldset className="participant-fieldset">
            <legend>Who’s included?</legend>
            <div className="participant-list">
              {data.members.map((member) =>
                renderParticipantOption(
                  member.userId,
                  memberLabel(member.userId, user, data.members),
                ),
              )}
              {formerParticipantIds.map((userId) =>
                renderParticipantOption(
                  userId,
                  memberLabel(userId, user, data.members),
                ),
              )}
            </div>
          </fieldset>
          <button
            className="button button-primary button-full"
            disabled={isSaving || selectedMembers.length === 0 || data.members.length === 0}
          >
            {isSaving
              ? 'Saving…'
              : editingSchedule
                ? 'Save schedule changes'
                : editingExpense
                  ? 'Save changes'
                  : recurrenceFrequency !== 'NONE'
                    ? 'Create reminder'
                    : 'Add expense'}
          </button>
          {(editingExpense || editingSchedule) && (
            <button
              className="button button-soft button-full"
              disabled={isSaving}
              onClick={resetForm}
              type="button"
            >
              Cancel editing
            </button>
          )}
        </form>
      </section>
    </div>
  )
}

function BalancesPanel({ data, user }: { data: GroupData; user: AuthUser }) {
  const balances = new Map(
    data.balances.map((balance) => [`${balance.currency}-${balance.userId}`, balance]),
  )
  const currencies = Array.from(new Set(data.balances.map((balance) => balance.currency)))

  return (
    <section className="content-card">
      <div className="card-heading">
        <div>
          <span className="eyebrow">FAIR IS CLEAR</span>
          <h2>Group balances</h2>
        </div>
        <span className="card-subtle">By currency</span>
      </div>
      {currencies.length === 0 ? (
        <p className="empty-inline">Balances appear once your group records an expense.</p>
      ) : (
        currencies.map((currency) => (
          <div className="balance-table-wrap" key={currency}>
            <h3 className="currency-heading">{currency}</h3>
            <div className="balance-table">
              {data.members.map((member) => {
                const balance = balances.get(`${currency}-${member.userId}`)
                const value = balance?.netBalance ?? 0
                return (
                  <div className="balance-table-row" key={member.userId}>
                    <span className="avatar member-avatar">
                      {member.userId === user.id
                        ? initials(user.displayName)
                        : String(member.userId).slice(-2)}
                    </span>
                    <span className="member-copy">
                      <strong>{memberLabel(member.userId, user, data.members)}</strong>
                      <small>
                        {value > 0 ? 'is owed' : value < 0 ? 'owes the group' : 'all settled'}
                      </small>
                    </span>
                    <strong
                      className={
                        value > 0
                          ? 'balance-positive'
                          : value < 0
                            ? 'balance-negative'
                            : 'balance-zero'
                      }
                    >
                      {formatMoney(value, currency)}
                    </strong>
                  </div>
                )
              })}
            </div>
          </div>
        ))
      )}
      <p className="card-footnote">
        Positive balances are owed to that member; negative balances mean they owe the group.
      </p>
    </section>
  )
}

function dateInputValue(date: Date) {
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${month}-${day}`
}

function csvCell(value: string) {
  const safeValue = /^[\t\r\n ]*[=+\-@]/.test(value) ? `'${value}` : value
  return `"${safeValue.replace(/"/g, '""')}"`
}

function ReportsPanel({ data, groupName }: { data: GroupData; groupName: string }) {
  const [toDate, setToDate] = useState(() => dateInputValue(new Date()))
  const [fromDate, setFromDate] = useState(() => {
    const now = new Date()
    return dateInputValue(new Date(now.getFullYear(), now.getMonth(), 1))
  })
  const rangeValid = fromDate !== '' && toDate !== '' && fromDate <= toDate
  const rangeError =
    !fromDate || !toDate
      ? 'Choose both dates to view a report.'
      : 'The start date must be on or before the end date.'
  const expenses = rangeValid
    ? data.expenses.filter(
        (expense) => expense.expenseDate >= fromDate && expense.expenseDate <= toDate,
      )
    : []

  const reportsByCurrency = new Map<
    string,
    {
      totalUnits: number
      expenseCount: number
      categories: Map<string, { totalUnits: number; count: number }>
    }
  >()
  for (const expense of expenses) {
    const amountUnits = Math.round(expense.amount * 10_000)
    const currencyReport = reportsByCurrency.get(expense.currency) ?? {
      totalUnits: 0,
      expenseCount: 0,
      categories: new Map<string, { totalUnits: number; count: number }>(),
    }
    const categoryReport = currencyReport.categories.get(expense.category) ?? {
      totalUnits: 0,
      count: 0,
    }
    currencyReport.totalUnits += amountUnits
    currencyReport.expenseCount += 1
    categoryReport.totalUnits += amountUnits
    categoryReport.count += 1
    currencyReport.categories.set(expense.category, categoryReport)
    reportsByCurrency.set(expense.currency, currencyReport)
  }

  const downloadCsv = () => {
    const rows = [
      [
        'expense_id',
        'expense_date',
        'description',
        'category',
        'paid_by_user_id',
        'created_by_user_id',
        'amount',
        'currency',
        'split_type',
        'participants',
      ],
      ...expenses.map((expense) => [
        String(expense.id),
        expense.expenseDate,
        expense.description,
        expense.category,
        String(expense.paidByUserId),
        String(expense.createdByUserId),
        expense.amount.toFixed(4),
        expense.currency,
        expense.splitType,
        expense.splits
          .map((split) => `${split.userId}:${split.amount.toFixed(4)}`)
          .join('; '),
      ]),
    ]
    const csv = `\uFEFF${rows.map((row) => row.map(csvCell).join(',')).join('\r\n')}`
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
    const link = document.createElement('a')
    const safeGroupName = groupName.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
    link.href = url
    link.download = `fairsplit-${safeGroupName || 'group'}-${fromDate}-to-${toDate}.csv`
    document.body.append(link)
    link.click()
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  }

  return (
    <div className="dashboard-stack">
      <section className="content-card">
        <div className="card-heading">
          <div>
            <span className="eyebrow">SPENDING OVERVIEW</span>
            <h2>Reports</h2>
          </div>
          <button
            className="button button-primary button-small"
            disabled={!rangeValid}
            onClick={downloadCsv}
            type="button"
          >
            Export CSV
          </button>
        </div>
        <div className="report-filters">
          <label>
            <span>From</span>
            <input
              aria-label="Report start date"
              onChange={(event) => setFromDate(event.target.value)}
              type="date"
              value={fromDate}
            />
          </label>
          <label>
            <span>To</span>
            <input
              aria-label="Report end date"
              onChange={(event) => setToDate(event.target.value)}
              type="date"
              value={toDate}
            />
          </label>
          <p className="report-count">
            {rangeValid ? `${expenses.length} expenses in this period` : rangeError}
          </p>
        </div>
      </section>

      {!rangeValid ? (
        <p className="empty-inline" role="alert">
          {rangeError}
        </p>
      ) : expenses.length === 0 ? (
        <section className="content-card">
          <p className="empty-inline">No expenses were recorded during this date range.</p>
        </section>
      ) : (
        Array.from(reportsByCurrency.entries())
          .sort(([currencyA], [currencyB]) => currencyA.localeCompare(currencyB))
          .map(([currency, report]) => (
            <section className="content-card report-card" key={currency}>
              <div className="card-heading">
                <div>
                  <span className="eyebrow">{currency} SPENDING</span>
                  <h2>{formatMoney(report.totalUnits / 10_000, currency)}</h2>
                </div>
                <span className="card-subtle">{report.expenseCount} expenses</span>
              </div>
              <div className="report-table-wrap">
                <table className="report-table">
                  <thead>
                    <tr>
                      <th scope="col">Category</th>
                      <th scope="col">Expenses</th>
                      <th scope="col">Share</th>
                      <th scope="col">Total</th>
                    </tr>
                  </thead>
                  <tbody>
                    {Array.from(report.categories.entries())
                      .sort(([, categoryA], [, categoryB]) => categoryB.totalUnits - categoryA.totalUnits)
                      .map(([category, summary]) => (
                        <tr key={category}>
                          <th scope="row">{category}</th>
                          <td>{summary.count}</td>
                          <td>{((summary.totalUnits / report.totalUnits) * 100).toFixed(1)}%</td>
                          <td>{formatMoney(summary.totalUnits / 10_000, currency)}</td>
                        </tr>
                      ))}
                  </tbody>
                </table>
              </div>
            </section>
          ))
      )}
    </div>
  )
}

function SettlementsPanel({
  api,
  data,
  groupId,
  isSaving,
  onAction,
  user,
}: {
  api: ApiClient
  data: GroupData
  groupId: number
  isSaving: boolean
  onAction: ActionRunner
  user: AuthUser
}) {
  const [fromUserId, setFromUserId] = useState(() =>
    data.members.some((member) => member.userId === user.id)
      ? String(user.id)
      : String(data.members[0]?.userId ?? ''),
  )
  const [toUserId, setToUserId] = useState(() =>
    String(data.members.find((member) => member.userId !== user.id)?.userId ?? ''),
  )
  const [amount, setAmount] = useState('')
  const [currency, setCurrency] = useState('USD')
  const [note, setNote] = useState('')

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const created = await onAction(
      () =>
        api.createSettlement(groupId, {
          fromUserId: Number(fromUserId),
          toUserId: Number(toUserId),
          amount,
          currency: currency.toUpperCase(),
          note: note.trim(),
        }),
      'Settlement recorded.',
    )
    if (created) {
      setAmount('')
      setNote('')
    }
  }

  return (
    <div className="panel-layout">
      <section className="content-card panel-main">
        <div className="card-heading">
          <div>
            <span className="eyebrow">CLOSE THE LOOP</span>
            <h2>Settlements</h2>
          </div>
          <span className="card-subtle">{data.settlements.length} recorded</span>
        </div>
        {data.settlements.length === 0 ? (
          <p className="empty-inline">No settlements yet. Record one when someone pays another back.</p>
        ) : (
          <div className="settlement-list">
            {data.settlements.map((settlement) => {
              const isParty =
                settlement.fromUserId === user.id || settlement.toUserId === user.id
              return (
                <article className="settlement-row" key={settlement.id}>
                  <span className="settlement-symbol">⇄</span>
                  <div className="settlement-copy">
                    <strong>
                      {memberLabel(settlement.fromUserId, user, data.members)}
                      <span aria-hidden="true"> → </span>
                      {memberLabel(settlement.toUserId, user, data.members)}
                    </strong>
                    <small>
                      {settlement.note || 'Settlement'} · {formatDate(settlement.createdAt)}
                    </small>
                  </div>
                  <strong className="settlement-amount">
                    {formatMoney(settlement.amount, settlement.currency)}
                  </strong>
                  <span className={`status-pill status-${settlement.status.toLowerCase()}`}>
                    {settlement.status.toLowerCase()}
                  </span>
                  {settlement.status === 'PENDING' && isParty && (
                    <div className="settlement-actions">
                      <button
                        className="button button-small button-soft"
                        disabled={isSaving}
                        onClick={() =>
                          void onAction(
                            () =>
                              api.updateSettlement(groupId, settlement.id, 'complete'),
                            'Settlement marked complete.',
                          )
                        }
                        type="button"
                      >
                        Complete
                      </button>
                      <button
                        aria-label="Cancel settlement"
                        className="text-button"
                        disabled={isSaving}
                        onClick={() =>
                          void onAction(
                            () => api.updateSettlement(groupId, settlement.id, 'cancel'),
                            'Settlement cancelled.',
                          )
                        }
                        type="button"
                      >
                        Cancel
                      </button>
                    </div>
                  )}
                </article>
              )
            })}
          </div>
        )}
      </section>

      <section className="content-card panel-form-card">
        <div className="card-heading">
          <div>
            <span className="eyebrow">PAY SOMEONE BACK</span>
            <h2>New settlement</h2>
          </div>
          <span className="card-icon">⇄</span>
        </div>
        <form className="stacked-form" onSubmit={submit}>
          <label>
            <span>From</span>
            <select
              onChange={(event) => setFromUserId(event.target.value)}
              required
              value={fromUserId}
            >
              {data.members.map((member) => (
                <option key={member.userId} value={member.userId}>
                  {memberLabel(member.userId, user, data.members)}
                </option>
              ))}
            </select>
          </label>
          <label>
            <span>To</span>
            <select
              onChange={(event) => setToUserId(event.target.value)}
              required
              value={toUserId}
            >
              <option value="" disabled>Select a member</option>
              {data.members.map((member) => (
                <option key={member.userId} value={member.userId}>
                  {memberLabel(member.userId, user, data.members)}
                </option>
              ))}
            </select>
          </label>
          <div className="form-grid">
            <label>
              <span>Amount</span>
              <input
                min="0.0001"
                onChange={(event) => setAmount(event.target.value)}
                placeholder="0.00"
                required
                step="0.0001"
                type="number"
                value={amount}
              />
            </label>
            <label>
              <span>Currency</span>
              <input
                maxLength={3}
                minLength={3}
                onChange={(event) => setCurrency(event.target.value.toUpperCase())}
                required
                value={currency}
              />
            </label>
          </div>
          <label>
            <span>Note <small>optional</small></span>
            <input
              maxLength={255}
              onChange={(event) => setNote(event.target.value)}
              placeholder="Dinner from Friday"
              value={note}
            />
          </label>
          <button
            className="button button-primary button-full"
            disabled={isSaving || data.members.length < 2}
          >
            {isSaving ? 'Saving…' : 'Record settlement'}
          </button>
          {data.members.length < 2 && (
            <p className="form-hint">A settlement needs at least two active members.</p>
          )}
        </form>
      </section>
    </div>
  )
}

function InvitationsPanel({
  api,
  canManage,
  createdInvitation,
  groupData,
  groupId,
  isSaving,
  onAction,
  onInvitationCreated,
  onJoined,
}: {
  api: ApiClient
  canManage: boolean
  createdInvitation: CreatedInvitation | null
  groupData: GroupData | null
  groupId: number | null
  isSaving: boolean
  onAction: ActionRunner
  onInvitationCreated: (groupId: number, invitation: CreatedInvitation) => void
  onJoined: (groupId: number) => void
}) {
  const [email, setEmail] = useState('')
  const [token, setToken] = useState(getInvitationTokenFromHash)
  const [copyFeedback, setCopyFeedback] = useState('')
  const createdToken = createdInvitation?.token ?? ''
  const invitationUrl = createdInvitation?.invitationUrl ?? ''
  const createdEmail = createdInvitation?.invitedEmail ?? ''
  const createdEmailSent = createdInvitation?.emailSent ?? false
  const mailtoUrl = createdEmail && !createdEmailSent
    ? `mailto:${encodeURIComponent(createdEmail)}?subject=${encodeURIComponent('Join my FairSplit group')}&body=${encodeURIComponent(
        `I invited you to join my group on FairSplit.\n\nOpen this invitation link:\n${invitationUrl}\n\nSign in or create an account using ${createdEmail} to accept the invite.`,
      )}`
    : ''

  const createInvitation = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (groupId === null) return
    const invitedEmail = email.trim()
    const invitation = await onAction<CreatedInvitation>(
      () => api.createInvitation(groupId, invitedEmail),
      'Invitation created. See the link and delivery status below.',
    )
    if (invitation) {
      onInvitationCreated(groupId, invitation)
    }
  }

  const copyInvitationLink = async () => {
    try {
      await navigator.clipboard.writeText(invitationUrl)
      setCopyFeedback('Invitation link copied.')
    } catch {
      setCopyFeedback('Clipboard access was blocked. Select the link above and copy it manually.')
    }
  }

  const acceptInvitation = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const result = await onAction(
      () => api.acceptInvitation(token.trim()),
      undefined,
    )
    if (!result) return
    setToken('')
    if (result.status === 'ACCEPTED') {
      window.history.replaceState(
        null,
        '',
        `${window.location.pathname}${window.location.search}`,
      )
      onJoined(result.groupId)
    } else {
      await onAction(async () => result, 'That invitation has expired.')
    }
  }

  return (
    <div className="panel-layout invitation-layout">
      <section className="content-card panel-main">
        <div className="card-heading">
          <div>
            <span className="eyebrow">BRING YOUR PEOPLE IN</span>
            <h2>Invitations</h2>
          </div>
          <span className="card-subtle">
            {groupId === null ? 'Join a group' : `${groupData?.invitations.length ?? 0} total`}
          </span>
        </div>

        {groupId === null ? (
          <p className="empty-inline">
            Choose a group to manage invitations, or accept an invite using its token.
          </p>
        ) : !canManage ? (
          <p className="empty-inline">Only group owners and admins can view or manage invitations.</p>
        ) : groupData?.invitations.length ? (
          <div className="invitation-list">
            {groupData.invitations.map((invitation) => (
              <article className="invitation-row" key={invitation.id}>
                <span className="invitation-symbol">✳</span>
                <span className="invitation-copy">
                  <strong>{invitation.invitedEmail || 'Open invitation'}</strong>
                  <small>Expires {formatDate(invitation.expiresAt)}</small>
                </span>
                <span className={`status-pill status-${invitation.status.toLowerCase()}`}>
                  {invitation.status.toLowerCase()}
                </span>
                {invitation.status === 'PENDING' && (
                  <button
                    className="text-button"
                    disabled={isSaving}
                    onClick={() =>
                      void onAction(
                        () => api.revokeInvitation(groupId, invitation.id),
                        'Invitation revoked.',
                      )
                    }
                    type="button"
                  >
                    Revoke
                  </button>
                )}
              </article>
            ))}
          </div>
        ) : (
          <p className="empty-inline">No invitations yet. Invite someone to join this group.</p>
        )}

        {groupId !== null && canManage && (
          <>
            <form className="invite-form" onSubmit={createInvitation}>
              <label>
                <span>Invite by email <small>leave blank for an open invite</small></span>
                <input
                  onChange={(event) => setEmail(event.target.value)}
                  placeholder="friend@example.com"
                  type="email"
                  value={email}
                />
              </label>
              <button className="button button-primary" disabled={isSaving}>
                Create invitation
              </button>
            </form>
            {createdToken && (
              <div className="token-display">
                <span className="eyebrow">INVITATION READY</span>
                <p>
                  {createdEmail
                    ? createdEmailSent
                      ? `Invitation email sent to ${createdEmail}. You can also share the link below.`
                      : `Email delivery is not enabled. Copy the link or open an email draft for ${createdEmail}.`
                    : 'Share this link with your friend. It can be accepted after they sign in.'}
                </p>
                <label className="share-link-field">
                  <span>Invitation link</span>
                  <input
                    aria-label="Invitation link"
                    onFocus={(event) => event.currentTarget.select()}
                    readOnly
                    value={invitationUrl}
                  />
                </label>
                <div className="invite-link-actions">
                  <button
                    className="button button-primary button-small"
                    onClick={() => void copyInvitationLink()}
                    type="button"
                  >
                    Copy link
                  </button>
                  {mailtoUrl && (
                    <a className="button button-soft button-small" href={mailtoUrl}>
                      Open email draft
                    </a>
                  )}
                </div>
                {copyFeedback && <small role="status">{copyFeedback}</small>}
                <details>
                  <summary>Show invitation token</summary>
                  <code>{createdToken}</code>
                </details>
                <small>Invite expires in 15 days. Keep this link private.</small>
              </div>
            )}
          </>
        )}
      </section>

      <section className="content-card panel-form-card">
        <div className="card-heading">
          <div>
            <span className="eyebrow">GOT AN INVITE?</span>
            <h2>Join a group</h2>
          </div>
          <span className="card-icon">↗</span>
        </div>
        <p className="form-intro">
          Paste the invitation token you received. Your account email must match if the invite is
          email-bound.
        </p>
        <form className="stacked-form" onSubmit={acceptInvitation}>
          <label>
            <span>Invitation token</span>
            <input
              autoComplete="off"
              onChange={(event) => setToken(event.target.value)}
              placeholder="Paste token here"
              required
              value={token}
            />
          </label>
          <button className="button button-primary button-full" disabled={isSaving}>
            {isSaving ? 'Joining…' : 'Accept invitation'}
          </button>
        </form>
      </section>
    </div>
  )
}
