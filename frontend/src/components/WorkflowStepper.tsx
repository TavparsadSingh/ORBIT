import type { Stage } from '../utils/workflow'

interface WorkflowStepperProps {
  stages: Stage[]
  current: string
}

/**
 * Horizontal stage indicator for the incident screen (UI §9/§10):
 * done stages are green, the active stage blue, future stages muted,
 * failed stages red.
 */
export function WorkflowStepper({ stages, current }: WorkflowStepperProps) {
  return (
    <ol className="stepper" aria-label={`Workflow stage: ${current}`}>
      {stages.map((stage, index) => (
        <li
          key={stage.key}
          className={`step step-${stage.tone}${stage.current ? ' step-current' : ''}`}
          aria-current={stage.current ? 'step' : undefined}
        >
          <span className="step-index" aria-hidden="true">
            {index + 1}
          </span>
          <span className="step-label">{stage.label}</span>
          {stage.current && <span className="step-flag">current</span>}
        </li>
      ))}
    </ol>
  )
}
