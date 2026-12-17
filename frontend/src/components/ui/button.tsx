/**
 * @deprecated — shadcn legacy. Use Button.jsx (default export from ./Button) instead.
 * variant="accent" is now available in Button.jsx as variant="accent".
 * This file is kept for backward compatibility but has no active consumers in frontend/src/.
 * Do NOT add new imports from this file. Migrate to Button.jsx.
 * Deprecado: 2026-05-15 — migración de variante accent completada en Button.jsx.
 */
import * as React from "react"
import { Slot } from "@radix-ui/react-slot"
import { cva, type VariantProps } from "class-variance-authority"

import { cn } from "@/lib/utils"

const buttonVariants = cva(
  // Base styles — respect VINDA design tokens via CSS vars
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-[var(--radius-sm)] text-sm font-medium transition-all duration-[var(--transition-fast)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--color-border-focus)] focus-visible:ring-offset-2 disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-events-none [&_svg]:size-4 [&_svg]:shrink-0",
  {
    variants: {
      variant: {
        default:
          // Primary — navy fill, white text
          "bg-[var(--color-primary)] text-white shadow-[var(--shadow-sm)] hover:bg-[var(--color-primary-hover)] active:bg-[var(--color-primary-active)]",
        accent:
          // Accent — teal fill (CTA buttons)
          "bg-[var(--color-accent)] text-white shadow-[var(--shadow-sm)] hover:bg-[var(--color-accent-hover)] active:bg-[var(--color-accent-active)]",
        destructive:
          "bg-[var(--color-error)] text-white shadow-[var(--shadow-sm)] hover:opacity-90",
        outline:
          "border border-[var(--color-border-strong)] bg-transparent text-[var(--color-text)] shadow-[var(--shadow-sm)] hover:bg-[var(--color-surface-hover)] hover:border-[var(--color-accent)]",
        secondary:
          "bg-[var(--color-surface)] text-[var(--color-text)] border border-[var(--color-border)] shadow-[var(--shadow-sm)] hover:bg-[var(--color-surface-hover)]",
        ghost:
          "bg-transparent text-[var(--color-text-secondary)] hover:bg-[var(--color-surface-hover)] hover:text-[var(--color-text)]",
        link:
          "text-[var(--color-accent)] underline-offset-4 hover:underline p-0 h-auto",
      },
      size: {
        default: "h-11 px-4 py-2",   // 44px — WCAG minimum touch target
        sm:      "h-8 rounded-[var(--radius-sm)] px-3 text-xs",
        lg:      "h-12 rounded-[var(--radius-md)] px-6 text-base",
        icon:    "h-11 w-11",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
    },
  }
)

export interface ButtonProps
  extends React.ButtonHTMLAttributes<HTMLButtonElement>,
    VariantProps<typeof buttonVariants> {
  asChild?: boolean
}

const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(
  ({ className, variant, size, asChild = false, ...props }, ref) => {
    const Comp = asChild ? Slot : "button"
    return (
      <Comp
        className={cn(buttonVariants({ variant, size, className }))}
        ref={ref}
        {...props}
      />
    )
  }
)
Button.displayName = "Button"

export { Button, buttonVariants }
