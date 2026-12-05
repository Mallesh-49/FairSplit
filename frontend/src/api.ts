export type AuthUser = {
  id: number
  email: string
  displayName: string
}

export type AuthResponse = {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: AuthUser
}

export type Group = {
  id: number
  name: string
  description: string | null
  createdByUserId: number
  createdAt: string
  updatedAt: string
}

export type GroupMember = {
  userId: number
  role: GroupRole
  status: 'ACTIVE' | 'LEFT'
  joinedAt: string
}

export type GroupRole = 'OWNER' | 'ADMIN' | 'MEMBER'

export type GroupBudget = {
  id: number
  groupId: number
  currency: string
  monthlyLimit: number
}

export type GroupActivity = {
  id: number
  groupId: number
  actorUserId: number
  eventType: string
  summary: string
  createdAt: string
}

export type ExpenseSplitType = 'EQUAL' | 'CUSTOM' | 'PERCENTAGE'

export type RecurrenceFrequency = 'WEEKLY' | 'MONTHLY'
export type RecurringExpenseStatus = 'ACTIVE' | 'CANCELLED' | 'COMPLETED'

export type RecurringExpense = {
  id: number
  groupId: number
  createdByUserId: number
  paidByUserId: number
  description: string
  category: string
  amount: number
  currency: string
  splitType: ExpenseSplitType
  frequency: RecurrenceFrequency
  startDate: string
  nextDueDate: string
  endDate: string | null
  status: RecurringExpenseStatus
  participants: ExpenseShare[]
}

export type ExpenseShare = {
  userId: number
  amount: number
  percentage: number | null
}

export type Expense = {
  id: number
  groupId: number
  paidByUserId: number
  createdByUserId: number
  description: string
  category: string
  amount: number
  currency: string
  splitType: ExpenseSplitType
  expenseDate: string
  createdAt: string
  splits: ExpenseShare[]
}

export type Balance = {
  userId: number
  currency: string
  netBalance: number
}

export type SettlementStatus = 'PENDING' | 'COMPLETED' | 'CANCELLED'

export type Settlement = {
  id: number
  groupId: number
  fromUserId: number
  toUserId: number
  recordedByUserId: number
  amount: number
  currency: string
  status: SettlementStatus
  note: string | null
  settledAt: string | null
  createdAt: string
  updatedAt: string
}

export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED'

export type Invitation = {
  id: number
  groupId: number
  invitedEmail: string | null
  status: InvitationStatus
  expiresAt: string
  createdAt: string
}

export type CreatedInvitation = {
  id: number
  groupId: number
  invitedEmail: string | null
  token: string
  expiresAt: string
  invitationUrl: string
  emailSent: boolean
}

export type CreateExpenseInput = {
  paidByUserId: number
  description: string
  category: string
  amount: string
  currency: string
  splitType: ExpenseSplitType
  expenseDate: string
  participants: {
    userId: number
    shareAmount?: string
    sharePercentage?: string
  }[]
}

export class ApiRequestError extends Error {
  readonly status: number

  constructor(message: string, status: number) {
    super(message)
    this.name = 'ApiRequestError'
    this.status = status
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

export function createApiClient(accessToken: string, onUnauthorized: () => void) {
  const request = async <T>(path: string, init: RequestInit = {}): Promise<T> => {
    const headers = new Headers(init.headers)
    headers.set('Accept', 'application/json')
    if (init.body !== undefined) headers.set('Content-Type', 'application/json')
    if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)

    const response = await fetch(path, { ...init, headers })
    const text = await response.text()
    let payload: unknown
    if (text) {
      try {
        payload = JSON.parse(text) as unknown
      } catch {
        payload = undefined
      }
    }

    if (!response.ok) {
      if (response.status === 401) onUnauthorized()
      const message =
        isRecord(payload) && typeof payload.message === 'string'
          ? payload.message
          : `Request failed (${response.status}).`
      throw new ApiRequestError(message, response.status)
    }

    return payload as T
  }

  const send = (method: string, value: unknown): RequestInit => ({
    method,
    body: JSON.stringify(value),
  })

  return {
    register: (email: string, displayName: string, password: string) =>
      request<AuthResponse>(
        '/api/auth/register',
        send('POST', { email, displayName, password }),
      ),
    login: (email: string, password: string) =>
      request<AuthResponse>('/api/auth/login', send('POST', { email, password })),
    listGroups: () => request<Group[]>('/api/groups'),
    createGroup: (name: string, description: string) =>
      request<Group>(
        '/api/groups',
        send('POST', { name, description: description || null }),
      ),
    getMembers: (groupId: number) =>
      request<GroupMember[]>(`/api/groups/${groupId}/members`),
    listBudgets: (groupId: number) =>
      request<GroupBudget[]>(`/api/groups/${groupId}/budgets`),
    listActivities: (groupId: number) =>
      request<GroupActivity[]>(`/api/groups/${groupId}/activities`),
    upsertBudget: (groupId: number, currency: string, monthlyLimit: string) =>
      request<GroupBudget>(
        `/api/groups/${groupId}/budgets`,
        send('PUT', { currency, monthlyLimit }),
      ),
    deleteBudget: (groupId: number, currency: string) =>
      request<void>(`/api/groups/${groupId}/budgets/${encodeURIComponent(currency)}`, {
        method: 'DELETE',
      }),
    updateMemberRole: (groupId: number, userId: number, role: 'ADMIN' | 'MEMBER') =>
      request<GroupMember>(
        `/api/groups/${groupId}/members/${userId}/role`,
        send('PATCH', { role }),
      ),
    transferOwnership: (groupId: number, newOwnerUserId: number) =>
      request<GroupMember>(
        `/api/groups/${groupId}/owner`,
        send('PATCH', { newOwnerUserId }),
      ),
    removeMember: (groupId: number, userId: number) =>
      request<void>(`/api/groups/${groupId}/members/${userId}`, {
        method: 'DELETE',
      }),
    leaveGroup: (groupId: number) =>
      request<void>(`/api/groups/${groupId}/members/me`, {
        method: 'DELETE',
      }),
    listExpenses: (groupId: number) =>
      request<Expense[]>(`/api/groups/${groupId}/expenses`),
    createExpense: (groupId: number, input: CreateExpenseInput) =>
      request<Expense>(
        `/api/groups/${groupId}/expenses`,
        send('POST', input),
      ),
    listRecurringExpenses: (groupId: number) =>
      request<RecurringExpense[]>(`/api/groups/${groupId}/recurring-expenses`),
    createRecurringExpense: (
      groupId: number,
      input: {
        template: CreateExpenseInput
        frequency: RecurrenceFrequency
        endDate: string | null
      },
    ) =>
      request<RecurringExpense>(
        `/api/groups/${groupId}/recurring-expenses`,
        send('POST', input),
      ),
    updateRecurringExpense: (
      groupId: number,
      recurringExpenseId: number,
      input: {
        template: CreateExpenseInput
        frequency: RecurrenceFrequency
        endDate: string | null
      },
    ) =>
      request<RecurringExpense>(
        `/api/groups/${groupId}/recurring-expenses/${recurringExpenseId}`,
        send('PUT', input),
      ),
    confirmRecurringOccurrence: (
      groupId: number,
      recurringExpenseId: number,
      expectedDueDate: string,
    ) =>
      request<Expense>(
        `/api/groups/${groupId}/recurring-expenses/${recurringExpenseId}/confirm`,
        send('POST', { expectedDueDate }),
      ),
    skipRecurringOccurrence: (
      groupId: number,
      recurringExpenseId: number,
      expectedDueDate: string,
    ) =>
      request<RecurringExpense>(
        `/api/groups/${groupId}/recurring-expenses/${recurringExpenseId}/skip`,
        send('POST', { expectedDueDate }),
      ),
    cancelRecurringExpense: (groupId: number, recurringExpenseId: number) =>
      request<void>(`/api/groups/${groupId}/recurring-expenses/${recurringExpenseId}`, {
        method: 'DELETE',
      }),
    updateExpense: (groupId: number, expenseId: number, input: CreateExpenseInput) =>
      request<Expense>(
        `/api/groups/${groupId}/expenses/${expenseId}`,
        send('PUT', input),
      ),
    deleteExpense: (groupId: number, expenseId: number) =>
      request<void>(`/api/groups/${groupId}/expenses/${expenseId}`, {
        method: 'DELETE',
      }),
    getBalances: (groupId: number) =>
      request<Balance[]>(`/api/groups/${groupId}/balances`),
    listSettlements: (groupId: number) =>
      request<Settlement[]>(`/api/groups/${groupId}/settlements`),
    createSettlement: (
      groupId: number,
      input: {
        fromUserId: number
        toUserId: number
        amount: string
        currency: string
        note: string
      },
    ) =>
      request<Settlement>(
        `/api/groups/${groupId}/settlements`,
        send('POST', input),
      ),
    updateSettlement: (
      groupId: number,
      settlementId: number,
      action: 'complete' | 'cancel',
    ) =>
      request<Settlement>(
        `/api/groups/${groupId}/settlements/${settlementId}/${action}`,
        send('POST', {}),
      ),
    listInvitations: (groupId: number) =>
      request<Invitation[]>(`/api/groups/${groupId}/invitations`),
    createInvitation: (groupId: number, invitedEmail: string) =>
      request<CreatedInvitation>(
        `/api/groups/${groupId}/invitations`,
        send('POST', { invitedEmail: invitedEmail || null }),
      ),
    revokeInvitation: (groupId: number, invitationId: number) =>
      request<Invitation>(
        `/api/groups/${groupId}/invitations/${invitationId}`,
        { method: 'DELETE' },
      ),
    acceptInvitation: (token: string) =>
      request<{ invitationId: number; groupId: number; status: InvitationStatus }>(
        '/api/invitations/accept',
        send('POST', { token }),
      ),
  }
}

export type ApiClient = ReturnType<typeof createApiClient>
