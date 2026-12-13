import { useEffect, useState, type FormEvent } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { ArrowLeft, ArrowRight, ShieldCheck } from "lucide-react";
import { useAuth } from "../context/AuthContext";
import { useToast } from "../context/ToastContext";
import { authApi, getErrorMessage } from "../lib/api";
import { useApi } from "../lib/useApi";
import { collectErrors, registerSchema } from "../lib/validation";
import { Button, Field, Input } from "../components/ui";

type Mode = "invite" | "bootstrap";

export default function RegisterPage() {
  const { register, bootstrap } = useAuth();
  const toast = useToast();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const inviteFromLink = searchParams.get("invite") ?? "";
  const registration = useApi(
    () => authApi.registrationStatus(),
    "registration-status",
  );

  const [values, setValues] = useState({
    fullName: "",
    email: "",
    password: "",
    confirmPassword: "",
    organizationName: "",
    invitationToken: inviteFromLink,
    bootstrapToken: "",
  });
  const [mode, setMode] = useState<Mode>("invite");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const bootstrapAvailable = registration.data?.bootstrapAvailable ?? false;
  const effectiveMode: Mode = inviteFromLink ? "invite" : mode;

  // Offer first-run setup only when the API reports that no account exists yet;
  // an invitation link always wins.
  useEffect(() => {
    if (!registration.data || inviteFromLink) return;
    setMode(registration.data.bootstrapAvailable ? "bootstrap" : "invite");
  }, [registration.data, inviteFromLink]);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setFormError(null);
    const parsed = registerSchema.safeParse(values);
    const nextErrors: Record<string, string> = parsed.success
      ? {}
      : collectErrors(parsed);

    if (effectiveMode === "invite") {
      if (!values.invitationToken.trim()) {
        nextErrors.invitationToken =
          "Paste the invitation token from your administrator";
      }
    } else {
      if (values.organizationName.trim().length < 2) {
        nextErrors.organizationName = "Enter the organization name";
      }
      if (!values.bootstrapToken.trim()) {
        nextErrors.bootstrapToken = "Enter the deployment bootstrap token";
      }
    }

    if (Object.keys(nextErrors).length > 0 || !parsed.success) {
      setErrors(nextErrors);
      return;
    }
    setErrors({});
    setSubmitting(true);
    try {
      if (effectiveMode === "bootstrap") {
        const user = await bootstrap({
          fullName: parsed.data.fullName,
          email: parsed.data.email,
          password: parsed.data.password,
          organizationName: values.organizationName.trim(),
          bootstrapToken: values.bootstrapToken.trim(),
        });
        toast.success(
          "Administrator created",
          `${user.email} now administers ${values.organizationName.trim()}. Bootstrap is disabled from now on.`,
        );
      } else {
        const user = await register({
          fullName: parsed.data.fullName,
          email: parsed.data.email,
          password: parsed.data.password,
          invitationToken: values.invitationToken.trim(),
        });
        toast.success(
          "Account created",
          `You joined with the ${user.role} role set by the invitation.`,
        );
      }
      navigate("/", { replace: true });
    } catch (error) {
      setFormError(getErrorMessage(error));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="grid min-h-screen lg:grid-cols-[1.05fr_1fr]">
      <section className="relative hidden flex-col justify-between overflow-hidden border-r border-line px-12 py-10 lg:flex">
        <div className="pointer-events-none absolute -right-24 bottom-20 h-72 w-72 rounded-full bg-ember/10 blur-3xl" />
        <Link to="/login" className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember text-sm font-bold text-ink-950">
            OP
          </div>
          <div>
            <p className="font-display text-lg leading-none text-paper">
              OpsPilot AI
            </p>
            <p className="mt-1 text-[10px] uppercase tracking-[0.24em] text-mist">
              Engineering operations copilot
            </p>
          </div>
        </Link>

        <div className="max-w-lg">
          <p className="overline mb-4">Invitation-only onboarding</p>
          <h1 className="font-display text-5xl leading-[1.05] tracking-tight text-paper">
            Join the operations room.
          </h1>
          <p className="mt-5 text-sm leading-relaxed text-mist">
            Accounts are created from an invitation issued by an organization
            administrator. The invitation fixes your organization and role, so
            nobody can grant themselves administrator access by signing up.
          </p>
          <div className="mt-8 flex items-start gap-3 rounded-xl border border-line bg-ink-900/60 p-4">
            <ShieldCheck className="mt-0.5 h-4 w-4 shrink-0 text-ember" />
            <p className="text-xs leading-relaxed text-paper/80">
              The very first administrator is created once, with a deployment
              bootstrap token, before the installation has any accounts.
              Passwords are hashed with BCrypt and access tokens expire after 30
              minutes.
            </p>
          </div>
        </div>

        <p className="max-w-md text-[11px] leading-relaxed text-mist">
          Demo environment. Do not reuse real production credentials.
        </p>
      </section>

      <section className="flex items-center justify-center px-5 py-10 sm:px-10">
        <div className="w-full max-w-md">
          <Link
            to="/login"
            className="mb-8 inline-flex items-center gap-1.5 text-xs text-mist transition-colors hover:text-paper"
          >
            <ArrowLeft className="h-3.5 w-3.5" />
            Back to sign in
          </Link>

          <p className="overline mb-2">Create account</p>
          <h2 className="font-display text-3xl tracking-tight text-paper">
            {effectiveMode === "bootstrap"
              ? "First-run setup"
              : "Accept invitation"}
          </h2>
          <p className="mt-2 text-sm text-mist">
            {effectiveMode === "bootstrap"
              ? "No organization exists yet. Create its first administrator with the deployment bootstrap token."
              : "Your invitation sets your organization and role. The token is single-use and expires after 72 hours."}
          </p>

          {bootstrapAvailable && !inviteFromLink && (
            <div className="mt-4 flex items-center gap-2 text-[11px] text-mist">
              <button
                type="button"
                onClick={() => setMode("invite")}
                className={
                  effectiveMode === "invite"
                    ? "text-paper underline decoration-ember/60 underline-offset-4"
                    : "hover:text-paper"
                }
              >
                I have an invitation
              </button>
              <span>·</span>
              <button
                type="button"
                onClick={() => setMode("bootstrap")}
                className={
                  effectiveMode === "bootstrap"
                    ? "text-paper underline decoration-ember/60 underline-offset-4"
                    : "hover:text-paper"
                }
              >
                First-run setup
              </button>
            </div>
          )}

          <form onSubmit={submit} className="mt-8 space-y-4" noValidate>
            {formError && (
              <div className="rounded-xl border border-red-500/25 bg-red-500/[0.07] px-4 py-3 text-xs leading-relaxed text-red-200">
                {formError}
              </div>
            )}

            <Field
              label="Full name"
              htmlFor="fullName"
              error={errors.fullName}
              required
            >
              <Input
                id="fullName"
                autoComplete="name"
                placeholder="Maya Rodriguez"
                value={values.fullName}
                onChange={(event) =>
                  setValues((current) => ({
                    ...current,
                    fullName: event.target.value,
                  }))
                }
              />
            </Field>

            <Field
              label="Work email"
              htmlFor="register-email"
              error={errors.email}
              required
            >
              <Input
                id="register-email"
                type="email"
                autoComplete="email"
                placeholder="you@company.com"
                value={values.email}
                onChange={(event) =>
                  setValues((current) => ({
                    ...current,
                    email: event.target.value,
                  }))
                }
              />
            </Field>

            {effectiveMode === "invite" ? (
              <Field
                label="Invitation token"
                htmlFor="invite-token"
                error={errors.invitationToken}
                hint={
                  inviteFromLink
                    ? "Loaded from your invitation link. It is bound to the invited email address."
                    : "Ask an administrator for an invitation link or token."
                }
                required
              >
                <Input
                  id="invite-token"
                  autoComplete="off"
                  spellCheck={false}
                  placeholder="Paste invitation token"
                  value={values.invitationToken}
                  onChange={(event) =>
                    setValues((current) => ({
                      ...current,
                      invitationToken: event.target.value,
                    }))
                  }
                />
              </Field>
            ) : (
              <>
                <Field
                  label="Organization name"
                  htmlFor="organization-name"
                  error={errors.organizationName}
                  required
                >
                  <Input
                    id="organization-name"
                    placeholder="Acme Reliability"
                    value={values.organizationName}
                    onChange={(event) =>
                      setValues((current) => ({
                        ...current,
                        organizationName: event.target.value,
                      }))
                    }
                  />
                </Field>
                <Field
                  label="Bootstrap token"
                  htmlFor="bootstrap-token"
                  error={errors.bootstrapToken}
                  hint="Server-side OPSPILOT_BOOTSTRAP_TOKEN. Never stored by the browser."
                  required
                >
                  <Input
                    id="bootstrap-token"
                    type="password"
                    autoComplete="off"
                    placeholder="Deployment bootstrap token"
                    value={values.bootstrapToken}
                    onChange={(event) =>
                      setValues((current) => ({
                        ...current,
                        bootstrapToken: event.target.value,
                      }))
                    }
                  />
                </Field>
              </>
            )}

            <Field
              label="Password"
              htmlFor="register-password"
              error={errors.password}
              hint="12+ chars, mixed case, number, symbol"
              required
            >
              <Input
                id="register-password"
                type="password"
                autoComplete="new-password"
                placeholder="••••••••••••"
                value={values.password}
                onChange={(event) =>
                  setValues((current) => ({
                    ...current,
                    password: event.target.value,
                  }))
                }
              />
            </Field>

            <Field
              label="Confirm password"
              htmlFor="confirm-password"
              error={errors.confirmPassword}
              required
            >
              <Input
                id="confirm-password"
                type="password"
                autoComplete="new-password"
                placeholder="••••••••••••"
                value={values.confirmPassword}
                onChange={(event) =>
                  setValues((current) => ({
                    ...current,
                    confirmPassword: event.target.value,
                  }))
                }
              />
            </Field>

            <Button
              type="submit"
              variant="primary"
              className="w-full"
              loading={submitting}
            >
              {effectiveMode === "bootstrap"
                ? "Create administrator"
                : "Create account"}
              <ArrowRight className="h-4 w-4" />
            </Button>
          </form>

          <p className="mt-5 text-center text-xs text-mist">
            Already registered?{" "}
            <Link
              to="/login"
              className="text-paper underline decoration-ember/60 underline-offset-4"
            >
              Sign in
            </Link>
          </p>
        </div>
      </section>
    </div>
  );
}
