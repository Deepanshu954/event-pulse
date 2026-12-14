import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Eye, EyeOff, LogIn } from 'lucide-react';
import { toast } from 'sonner';
import { AuthLayout } from '@/features/auth/components/AuthLayout';
import { authApi } from '@/features/auth/api/authApi';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import { extractApiErrorMessage } from '@/lib/apiClient';
import { Input } from '@/components/ui/Input';
import { Button } from '@/components/ui/Button';
import { ErrorBanner } from '@/components/feedback/FeedbackStates';

const loginSchema = z.object({
  email: z.string().trim().email('Please enter a valid email address'),
  password: z.string().min(1, 'Password is required'),
});

type LoginFormValues = z.infer<typeof loginSchema>;

export default function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const setSession = useAuthStore((state) => state.setSession);
  const [serverError, setServerError] = useState<string | null>(null);
  const [showPassword, setShowPassword] = useState(false);

  const {
    register,
    handleSubmit,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });

  const redirectTo =
    (location.state as { from?: string } | null)?.from &&
    typeof (location.state as { from?: string }).from === 'string'
      ? (location.state as { from: string }).from
      : '/events';

  const onSubmit = async (values: LoginFormValues) => {
    setServerError(null);
    try {
      const response = await authApi.login(values);
      setSession(response.accessToken, response.user);
      toast.success(`Welcome back, ${response.user.fullName}`);
      navigate(redirectTo, { replace: true });
    } catch (error) {
      setServerError(extractApiErrorMessage(error, 'Unable to sign in. Please verify your credentials.'));
    }
  };

  const demoEnabled = import.meta.env.VITE_ENABLE_DEMO_LOGIN === 'true';
  const demoAttendeeEmail = import.meta.env.VITE_DEMO_ATTENDEE_EMAIL ?? '';
  const demoAttendeePassword = import.meta.env.VITE_DEMO_ATTENDEE_PASSWORD ?? '';
  const demoAdminEmail = import.meta.env.VITE_DEMO_ADMIN_EMAIL ?? '';
  const demoAdminPassword = import.meta.env.VITE_DEMO_ADMIN_PASSWORD ?? '';

  const fillDemoAccount = (email: string, password: string) => {
    setValue('email', email, { shouldValidate: true });
    setValue('password', password, { shouldValidate: true });
    setServerError(null);
  };

  return (
    <AuthLayout
      title="Sign in to EventPulse"
      subtitle="Access upcoming events, manage your bookings, or administer inventory."
    >
      <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
        {serverError && <ErrorBanner message={serverError} />}

        <Input
          label="Email address"
          type="email"
          autoComplete="email"
          placeholder="you@example.com"
          error={errors.email?.message}
          {...register('email')}
        />

        <div className="relative">
          <Input
            label="Password"
            type={showPassword ? 'text' : 'password'}
            autoComplete="current-password"
            placeholder="Enter your password"
            error={errors.password?.message}
            className="pr-10"
            {...register('password')}
          />
          <button
            type="button"
            onClick={() => setShowPassword((prev) => !prev)}
            aria-label={showPassword ? 'Hide password' : 'Show password'}
            className="absolute top-8 right-2.5 rounded-md p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
          >
            {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
          </button>
        </div>

        <Button type="submit" isLoading={isSubmitting} className="w-full" size="lg">
          <LogIn className="h-4 w-4" />
          Sign In
        </Button>

        {demoEnabled && ((demoAttendeeEmail && demoAttendeePassword) || (demoAdminEmail && demoAdminPassword)) && (
          <div className="rounded-xl border border-slate-200 bg-slate-50 p-3.5">
            <p className="mb-2 text-xs font-semibold uppercase tracking-wider text-slate-500">
              Demo Quick Fill (Explicitly Enabled Sandbox)
            </p>
            <div className="grid grid-cols-2 gap-2">
              {demoAttendeeEmail && demoAttendeePassword && (
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={() => fillDemoAccount(demoAttendeeEmail, demoAttendeePassword)}
                >
                  Attendee Demo
                </Button>
              )}
              {demoAdminEmail && demoAdminPassword && (
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={() => fillDemoAccount(demoAdminEmail, demoAdminPassword)}
                >
                  Admin Demo
                </Button>
              )}
            </div>
          </div>
        )}

        <p className="pt-2 text-center text-sm text-slate-600">
          New to EventPulse?{' '}
          <Link to="/register" className="font-semibold text-indigo-600 hover:text-indigo-700">
            Create an account
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
