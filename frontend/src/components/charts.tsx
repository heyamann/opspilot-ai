import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import type { HealthPoint, HealthSlice, TrendPoint } from '../lib/types'

const axisStyle = {
  fontSize: 10,
  fill: '#9A9AA3',
  fontFamily: 'inherit',
}

const tooltipStyle = {
  backgroundColor: '#131318',
  border: '1px solid #26262E',
  borderRadius: '12px',
  fontSize: '12px',
  color: '#F3F1EC',
}

const healthColors: Record<string, string> = {
  HEALTHY: '#34D399',
  DEGRADED: '#FBBF24',
  DOWN: '#F87171',
  MAINTENANCE: '#6E6E7A',
}

export function HealthDistributionChart({ data }: { data: HealthSlice[] }) {
  const chartData = data.map((slice) => ({
    name: slice.status.charAt(0) + slice.status.slice(1).toLowerCase(),
    status: slice.status,
    count: slice.count,
  }))

  return (
    <ResponsiveContainer width="100%" height={228}>
      <BarChart data={chartData} layout="vertical" margin={{ top: 4, right: 16, bottom: 4, left: 0 }}>
        <CartesianGrid horizontal={false} stroke="#26262E" strokeDasharray="3 3" />
        <XAxis type="number" allowDecimals={false} tick={axisStyle} axisLine={false} tickLine={false} />
        <YAxis
          type="category"
          dataKey="name"
          width={86}
          tick={axisStyle}
          axisLine={false}
          tickLine={false}
        />
        <Tooltip contentStyle={tooltipStyle} cursor={{ fill: 'rgba(255,255,255,0.03)' }} />
        <Bar dataKey="count" radius={[0, 4, 4, 0]} barSize={16}>
          {chartData.map((entry) => (
            <Cell key={entry.status} fill={healthColors[entry.status] ?? '#FF5C1A'} />
          ))}
        </Bar>
      </BarChart>
    </ResponsiveContainer>
  )
}

export function MetricHistoryChart({
  points,
  unit,
  metricName,
}: {
  points: HealthPoint[]
  unit?: string | null
  metricName: string
}) {
  const chartData = points.map((point) => ({
    time: new Date(point.occurredAt).toLocaleTimeString('en-GB', {
      hour: '2-digit',
      minute: '2-digit',
    }),
    value: point.value,
  }))

  return (
    <ResponsiveContainer width="100%" height={240}>
      <LineChart data={chartData} margin={{ top: 8, right: 12, bottom: 0, left: -12 }}>
        <CartesianGrid stroke="#202027" strokeDasharray="3 3" vertical={false} />
        <XAxis dataKey="time" tick={axisStyle} axisLine={false} tickLine={false} minTickGap={24} />
        <YAxis tick={axisStyle} axisLine={false} tickLine={false} width={56} />
        <Tooltip
          contentStyle={tooltipStyle}
          formatter={(value: number | string) => [`${value}${unit ? ` ${unit}` : ''}`, metricName]}
        />
        <Line
          type="monotone"
          dataKey="value"
          name={metricName}
          stroke="#FF5C1A"
          strokeWidth={2}
          dot={false}
          isAnimationActive={false}
        />
      </LineChart>
    </ResponsiveContainer>
  )
}

export function IncidentTrendChart({ data }: { data: TrendPoint[] }) {
  const chartData = data.map((point) => ({
    date: new Date(`${point.date}T00:00:00Z`).toLocaleDateString('en-GB', { day: '2-digit', month: 'short' }),
    created: point.created,
    resolved: point.resolved,
  }))

  return (
    <ResponsiveContainer width="100%" height={252}>
      <AreaChart data={chartData} margin={{ top: 8, right: 8, bottom: 0, left: -20 }}>
        <defs>
          <linearGradient id="createdFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#FF5C1A" stopOpacity={0.35} />
            <stop offset="100%" stopColor="#FF5C1A" stopOpacity={0.02} />
          </linearGradient>
          <linearGradient id="resolvedFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#34D399" stopOpacity={0.18} />
            <stop offset="100%" stopColor="#34D399" stopOpacity={0.01} />
          </linearGradient>
        </defs>
        <CartesianGrid stroke="#202027" strokeDasharray="3 3" vertical={false} />
        <XAxis dataKey="date" tick={axisStyle} axisLine={false} tickLine={false} minTickGap={18} />
        <YAxis allowDecimals={false} tick={axisStyle} axisLine={false} tickLine={false} />
        <Tooltip contentStyle={tooltipStyle} />
        <Area
          type="monotone"
          dataKey="created"
          name="Opened"
          stroke="#FF5C1A"
          strokeWidth={2}
          fill="url(#createdFill)"
        />
        <Area
          type="monotone"
          dataKey="resolved"
          name="Resolved"
          stroke="#34D399"
          strokeWidth={1.6}
          fill="url(#resolvedFill)"
        />
      </AreaChart>
    </ResponsiveContainer>
  )
}
