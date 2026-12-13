import { useState, type FormEvent } from "react";
import {
  Building2,
  Copy,
  KeyRound,
  LockKeyhole,
  MailPlus,
  ShieldCheck,
  Trash2,
  Users,
} from "lucide-react";
import {
  authApi,
  getErrorMessage,
  organizationsApi,
  usersApi,
} from "../lib/api";
import { useApi } from "../lib/useApi";
import { formatDateTime } from "../lib/format";
import { useAuth } from "../context/AuthContext";
import { useToast } from "../context/ToastContext";
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  Field,
  Input,
  LoadingBlock,
  Meta,
  Modal,
  PageHeader,
  Select,
} from "../components/ui";
import { RoleBadge } from "../components/status";
import { changePasswordSchema, collectErrors } from "../lib/validation";
import type {
  InvitationCreated,
  OrganizationInvitation,
  Role,
} from "../lib/types";

export default function SettingsPage() {
  const { user, hasRole } = useAuth();
  const toast = useToast();
  const isAdmin = hasRole("ADMIN");

  const [passwords, setPasswords] = useState({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [passwordErrors, setPasswordErrors] = useState<Record<string, string>>(
    {},
  );
  const [changingPassword, setChangingPassword] = useState(false);

  const team = useApi(
    () => (isAdmin ? usersApi.list() : Promise.resolve([])),
    `team-${isAdmin}`,
  );
  const [updatingId, setUpdatingId] = useState<number | null>(null);

  const organization = useApi(
    () => organizationsApi.current(),
    "organization-current",
  );
  const invitations = useApi(
    () =>
      isAdmin
        ? organizationsApi.invitations()
        : Promise.resolve<OrganizationInvitation[]>([]),
    `organization-invitations-${isAdmin}`,
  );

  const [inviteOpen, setInviteOpen] = useState(false);
  const [inviteValues, setInviteValues] = useState<{
    email: string;
    role: Role;
  }>({
    email: "",
    role: "VIEWER",
  });
  const [inviteError, setInviteError] = useState<string | null>(null);
  const [inviting, setInviting] = useState(false);
  const [createdInvitation, setCreatedInvitation] =
    useState<InvitationCreated | null>(null);
  const [revokingId, setRevokingId] = useState<number | null>(null);

  const sendInvitation = async () => {
    setInviteError(null);
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(inviteValues.email.trim())) {
      setInviteError("Enter a valid email address");
      return;
    }
    setInviting(true);
    try {
      const created = await organizationsApi.invite({
        email: inviteValues.email.trim(),
        role: inviteValues.role,
      });
      setCreatedInvitation(created);
      setInviteValues({ email: "", role: "VIEWER" });
      invitations.reload();
      toast.success(
        "Invitation created",
        `Send the single-use link to ${created.email}.`,
      );
    } catch (cause) {
      setInviteError(getErrorMessage(cause));
    } finally {
      setInviting(false);
    }
  };

  const revokeInvitation = async (invitation: OrganizationInvitation) => {
    setRevokingId(invitation.id);
    try {
      await organizationsApi.revokeInvitation(invitation.id);
      toast.success(
        "Invitation revoked",
        `${invitation.email} can no longer use the link.`,
      );
      invitations.reload();
    } catch (cause) {
      toast.error("Could not revoke the invitation", getErrorMessage(cause));
    } finally {
      setRevokingId(null);
    }
  };

  const copyInvitationLink = async (invitation: InvitationCreated) => {
    const link = `${window.location.origin}${invitation.registerPath}`;
    try {
      await navigator.clipboard.writeText(link);
      toast.success(
        "Invitation link copied",
        "It expires automatically and works once.",
      );
    } catch {
      toast.error(
        "Could not copy the link",
        "Select and copy the token manually.",
      );
    }
  };

  const changePassword = async (event: FormEvent) => {
    event.preventDefault();
    const parsed = changePasswordSchema.safeParse(passwords);
    if (!parsed.success) {
      setPasswordErrors(collectErrors(parsed));
      return;
    }
    setPasswordErrors({});
    setChangingPassword(true);
    try {
      await authApi.changePassword({
        currentPassword: parsed.data.currentPassword,
        newPassword: parsed.data.newPassword,
      });
      toast.success(
        "Password updated",
        "The change was written to the audit trail.",
      );
      setPasswords({
        currentPassword: "",
        newPassword: "",
        confirmPassword: "",
      });
    } catch (cause) {
      toast.error("Could not change the password", getErrorMessage(cause));
    } finally {
      setChangingPassword(false);
    }
  };

  const updateRole = async (id: number, role: Role) => {
    setUpdatingId(id);
    try {
      await usersApi.updateRole(id, role);
      toast.success(
        "Role updated",
        "The change is recorded in the audit trail.",
      );
      team.reload();
    } catch (cause) {
      toast.error("Could not update the role", getErrorMessage(cause));
    } finally {
      setUpdatingId(null);
    }
  };

  const toggleStatus = async (id: number, active: boolean) => {
    setUpdatingId(id);
    try {
      await usersApi.updateStatus(id, active);
      toast.success(active ? "Account activated" : "Account deactivated");
      team.reload();
    } catch (cause) {
      toast.error("Could not update the account", getErrorMessage(cause));
    } finally {
      setUpdatingId(null);
    }
  };

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Account"
        title="Settings"
        description="Profile, credential rotation, team access and the security posture of this demo deployment."
      />

      <div className="grid gap-5 xl:grid-cols-3">
        <Card title="Profile" className="xl:col-span-2">
          <dl className="grid gap-5 sm:grid-cols-3">
            <Meta label="Full name">{user?.fullName}</Meta>
            <Meta label="Email">{user?.email}</Meta>
            <Meta label="Role">{user && <RoleBadge value={user.role} />}</Meta>
            <Meta label="Account status">
              {user?.active ? "Active" : "Deactivated"}
            </Meta>
            <Meta label="Last login">{formatDateTime(user?.lastLoginAt)}</Meta>
            <Meta label="Member since">{formatDateTime(user?.createdAt)}</Meta>
          </dl>
        </Card>

        <Card title="Session security">
          <ul className="space-y-3 text-[11px] leading-relaxed text-mist">
            <li className="flex items-start gap-2">
              <LockKeyhole className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ember" />
              Bearer token expires after 30 minutes and is held in session
              storage, not persistent local storage.
            </li>
            <li className="flex items-start gap-2">
              <ShieldCheck className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ember" />
              Every protected API call revalidates the token against the active
              user record.
            </li>
            <li className="flex items-start gap-2">
              <KeyRound className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ember" />
              Logout discards the client token. Short expiry, not a server
              denylist, bounds the window.
            </li>
          </ul>
        </Card>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Card
          title="Organization"
          description="Read directly from GET /organizations/current for the tenant of this session."
          className="xl:col-span-2"
        >
          {organization.error ? (
            <ErrorState
              message={organization.error}
              onRetry={organization.reload}
            />
          ) : organization.loading && !organization.data ? (
            <LoadingBlock rows={3} />
          ) : !organization.data ? (
            <EmptyState
              icon={Building2}
              title="No organization data"
              description="The API did not return an organization for this session."
            />
          ) : (
            <dl className="grid gap-5 sm:grid-cols-3">
              <Meta label="Name">{organization.data.name}</Meta>
              <Meta label="Identifier">
                <span className="font-mono text-xs">
                  {organization.data.slug}
                </span>
              </Meta>
              <Meta label="Created">
                {formatDateTime(organization.data.createdAt)}
              </Meta>
              <Meta label="Members">{organization.data.memberCount}</Meta>
              <Meta label="Services">{organization.data.serviceCount}</Meta>
              <Meta label="Status">
                {organization.data.archived ? "Archived" : "Active"}
              </Meta>
              {organization.data.description && (
                <div className="sm:col-span-3">
                  <Meta label="Description">
                    {organization.data.description}
                  </Meta>
                </div>
              )}
            </dl>
          )}
        </Card>

        <Card
          title="Onboarding"
          description="How new accounts join this organization."
        >
          <ul className="space-y-3 text-[11px] leading-relaxed text-mist">
            <li className="flex items-start gap-2">
              <MailPlus className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ember" />
              Administrators issue single-use invitations bound to one email
              address and role.
            </li>
            <li className="flex items-start gap-2">
              <ShieldCheck className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ember" />
              Public sign-up cannot create an organization or grant
              administrator access.
            </li>
            <li className="flex items-start gap-2">
              <KeyRound className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ember" />
              Invitations expire after 72 hours and can be revoked before they
              are used.
            </li>
          </ul>
          {isAdmin && (
            <Button
              size="sm"
              variant="primary"
              icon={MailPlus}
              className="mt-4"
              onClick={() => {
                setCreatedInvitation(null);
                setInviteError(null);
                setInviteOpen(true);
              }}
            >
              Invite member
            </Button>
          )}
        </Card>
      </div>

      {isAdmin && (
        <Card
          title="Invitations"
          description="Pending, accepted and revoked invitations for this organization."
          padded={false}
        >
          {invitations.error ? (
            <div className="p-5">
              <ErrorState
                message={invitations.error}
                onRetry={invitations.reload}
              />
            </div>
          ) : invitations.loading && !invitations.data ? (
            <div className="p-5">
              <LoadingBlock rows={3} />
            </div>
          ) : !invitations.data || invitations.data.length === 0 ? (
            <EmptyState
              icon={MailPlus}
              title="No invitations yet"
              description="Invite a teammate to give them an account with a fixed role."
            />
          ) : (
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Email</th>
                    <th>Role</th>
                    <th>Invited by</th>
                    <th>Expires</th>
                    <th>Status</th>
                    <th className="text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {invitations.data.map((invitation) => (
                    <tr key={invitation.id}>
                      <td className="text-xs text-paper">{invitation.email}</td>
                      <td>
                        <RoleBadge value={invitation.role} />
                      </td>
                      <td className="text-xs text-mist">
                        {invitation.invitedBy}
                      </td>
                      <td className="text-xs text-mist">
                        {formatDateTime(invitation.expiresAt)}
                      </td>
                      <td className="text-xs">
                        {invitation.accepted ? (
                          <span className="text-emerald-300">Accepted</span>
                        ) : invitation.revoked ? (
                          <span className="text-red-300">Revoked</span>
                        ) : invitation.expired ? (
                          <span className="text-amber-300">Expired</span>
                        ) : (
                          <span className="text-ember-400">Pending</span>
                        )}
                      </td>
                      <td className="text-right">
                        <Button
                          size="sm"
                          variant="ghost"
                          icon={Trash2}
                          disabled={
                            invitation.accepted ||
                            invitation.revoked ||
                            revokingId === invitation.id
                          }
                          onClick={() => revokeInvitation(invitation)}
                        >
                          Revoke
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}

      <div className="grid gap-5 xl:grid-cols-2">
        <Card
          title="Change password"
          description="BCrypt hashed with cost 12. Current password is required."
        >
          <form onSubmit={changePassword} className="space-y-4" noValidate>
            <Field
              label="Current password"
              htmlFor="current-password"
              error={passwordErrors.currentPassword}
              required
            >
              <Input
                id="current-password"
                type="password"
                autoComplete="current-password"
                value={passwords.currentPassword}
                onChange={(event) =>
                  setPasswords((current) => ({
                    ...current,
                    currentPassword: event.target.value,
                  }))
                }
              />
            </Field>
            <Field
              label="New password"
              htmlFor="new-password"
              error={passwordErrors.newPassword}
              hint="12+ chars, mixed case, number, symbol"
              required
            >
              <Input
                id="new-password"
                type="password"
                autoComplete="new-password"
                value={passwords.newPassword}
                onChange={(event) =>
                  setPasswords((current) => ({
                    ...current,
                    newPassword: event.target.value,
                  }))
                }
              />
            </Field>
            <Field
              label="Confirm new password"
              htmlFor="confirm-password"
              error={passwordErrors.confirmPassword}
              required
            >
              <Input
                id="confirm-password"
                type="password"
                autoComplete="new-password"
                value={passwords.confirmPassword}
                onChange={(event) =>
                  setPasswords((current) => ({
                    ...current,
                    confirmPassword: event.target.value,
                  }))
                }
              />
            </Field>
            <Button type="submit" variant="primary" loading={changingPassword}>
              Update password
            </Button>
          </form>
        </Card>

        <Card title="Demo deployment notice">
          <div className="space-y-3 text-[11px] leading-relaxed text-mist">
            <p>
              This application ships with simulated services, logs and
              incidents. The investigation engine is deterministic and
              rule-based; it never calls an external AI model and never claims a
              connection to real production infrastructure.
            </p>
            <p>
              Demo accounts use the shared password pattern shown in the README.
              Rotate or remove every seeded account and set{" "}
              <code className="font-mono text-paper">
                OPSPILOT_SEED_DEMO_DATA=false
              </code>{" "}
              before any public deployment.
            </p>
            <p>
              Approval rules: requesters cannot decide their own request, high
              risk actions require an administrator, and rejected or expired
              requests can never execute.
            </p>
          </div>
        </Card>
      </div>

      {isAdmin && (
        <Card
          title="Team access"
          description="Role changes and account deactivation are enforced by the API and written to the audit trail."
          padded={false}
        >
          {team.error ? (
            <div className="p-5">
              <ErrorState message={team.error} onRetry={team.reload} />
            </div>
          ) : team.loading && !team.data ? (
            <div className="p-5">
              <LoadingBlock rows={4} />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Member</th>
                    <th>Role</th>
                    <th>Status</th>
                    <th>Last login</th>
                    <th className="text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {(team.data ?? []).map((member) => {
                    const isSelf = member.id === user?.id;
                    return (
                      <tr key={member.id}>
                        <td>
                          <p className="text-xs font-medium text-paper">
                            {member.fullName}
                            {isSelf && (
                              <span className="ml-2 text-[10px] text-mist">
                                you
                              </span>
                            )}
                          </p>
                          <p className="mt-0.5 text-[10px] text-mist">
                            {member.email}
                          </p>
                        </td>
                        <td>
                          <Select
                            aria-label={`Role for ${member.fullName}`}
                            className="w-32"
                            value={member.role}
                            disabled={isSelf || updatingId === member.id}
                            onChange={(event) =>
                              updateRole(member.id, event.target.value as Role)
                            }
                          >
                            <option value="ADMIN">Admin</option>
                            <option value="ENGINEER">Engineer</option>
                            <option value="VIEWER">Viewer</option>
                          </Select>
                        </td>
                        <td>
                          <span
                            className={
                              member.active
                                ? "text-xs text-emerald-300"
                                : "text-xs text-red-300"
                            }
                          >
                            {member.active ? "Active" : "Deactivated"}
                          </span>
                        </td>
                        <td className="text-xs text-mist">
                          {formatDateTime(member.lastLoginAt)}
                        </td>
                        <td className="text-right">
                          <Button
                            size="sm"
                            variant="ghost"
                            disabled={isSelf || updatingId === member.id}
                            onClick={() =>
                              toggleStatus(member.id, !member.active)
                            }
                          >
                            {member.active ? "Deactivate" : "Activate"}
                          </Button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
          <div className="flex items-start gap-2 border-t border-line px-5 py-3 text-[10px] leading-relaxed text-mist">
            <Users className="mt-0.5 h-3 w-3 shrink-0" />
            You cannot change your own role or deactivate your own account. At
            least one active administrator must remain.
          </div>
        </Card>
      )}

      <Modal
        open={inviteOpen}
        onClose={() => {
          setInviteOpen(false);
          setCreatedInvitation(null);
        }}
        title="Invite a member"
        description="The invitee joins this organization with exactly the role you choose. The link works once and expires in 72 hours."
        footer={
          createdInvitation ? (
            <Button
              variant="primary"
              onClick={() => {
                setInviteOpen(false);
                setCreatedInvitation(null);
              }}
            >
              Done
            </Button>
          ) : (
            <>
              <Button
                variant="ghost"
                onClick={() => setInviteOpen(false)}
                disabled={inviting}
              >
                Cancel
              </Button>
              <Button
                variant="primary"
                loading={inviting}
                onClick={sendInvitation}
              >
                Create invitation
              </Button>
            </>
          )
        }
      >
        {createdInvitation ? (
          <div className="space-y-4">
            <p className="text-xs leading-relaxed text-mist">
              Send this single-use link to{" "}
              <span className="text-paper">{createdInvitation.email}</span>.
              OpsPilot does not send email, so copy it into your own channel.
            </p>
            <Field label="Registration link" htmlFor="invitation-link">
              <Input
                id="invitation-link"
                readOnly
                value={`${window.location.origin}${createdInvitation.registerPath}`}
                onFocus={(event) => event.currentTarget.select()}
              />
            </Field>
            <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-mist">
              <span>Role: {createdInvitation.role}</span>
              <span>Expires {formatDateTime(createdInvitation.expiresAt)}</span>
            </div>
            <Button
              size="sm"
              variant="secondary"
              icon={Copy}
              onClick={() => copyInvitationLink(createdInvitation)}
            >
              Copy link
            </Button>
            <p className="rounded-xl border border-line bg-ink-950/40 px-4 py-3 font-mono text-[10px] leading-relaxed text-mist">
              token: {createdInvitation.token}
            </p>
          </div>
        ) : (
          <div className="space-y-4">
            {inviteError && (
              <div className="rounded-xl border border-red-500/25 bg-red-500/[0.07] px-4 py-3 text-xs leading-relaxed text-red-200">
                {inviteError}
              </div>
            )}
            <Field label="Work email" htmlFor="invite-email" required>
              <Input
                id="invite-email"
                type="email"
                placeholder="teammate@company.com"
                value={inviteValues.email}
                onChange={(event) =>
                  setInviteValues((current) => ({
                    ...current,
                    email: event.target.value,
                  }))
                }
              />
            </Field>
            <Field label="Role" htmlFor="invite-role" required>
              <Select
                id="invite-role"
                value={inviteValues.role}
                onChange={(event) =>
                  setInviteValues((current) => ({
                    ...current,
                    role: event.target.value as Role,
                  }))
                }
              >
                <option value="VIEWER">Viewer · read-only</option>
                <option value="ENGINEER">
                  Engineer · incidents and investigations
                </option>
                <option value="ADMIN">Admin · full control</option>
              </Select>
            </Field>
            <p className="text-[11px] leading-relaxed text-mist">
              Accounts are global across organizations, so an email that already
              has an account cannot be invited. Use the team table below to
              change an existing member's role.
            </p>
          </div>
        )}
      </Modal>
    </div>
  );
}
