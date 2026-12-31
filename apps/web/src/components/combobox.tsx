import { useId, useState, type ReactNode } from "react";

/**
 * A text field with a list of options under it (an ARIA combobox): typing
 * filters, arrow keys move, Enter or a click chooses, Escape closes. The
 * caller owns the text and the options.
 */
export function Combobox<T>({
  label,
  ariaLabel,
  value,
  placeholder,
  emptyText,
  maxLength = 200,
  className,
  options,
  keyOf,
  renderOption,
  onType,
  onChoose,
}: {
  label: string;
  ariaLabel: string;
  value: string;
  placeholder?: string;
  /** Shown in the open list when there are no options. */
  emptyText?: string;
  maxLength?: number;
  className?: string;
  options: T[];
  keyOf: (option: T) => string;
  renderOption: (option: T) => ReactNode;
  onType: (value: string) => void;
  onChoose: (option: T) => void;
}) {
  const listId = useId();
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const showing = open && options.length > 0;

  const choose = (index: number) => {
    const option = options[index];
    if (option === undefined) {
      return;
    }
    setOpen(false);
    onChoose(option);
  };

  return (
    <div className={className ? `combobox ${className}` : "combobox"}>
      <label>
        {label}
        <input
          role="combobox"
          aria-label={ariaLabel}
          aria-expanded={showing}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={showing ? `${listId}-${active}` : undefined}
          value={value}
          maxLength={maxLength}
          placeholder={placeholder}
          autoComplete="off"
          onChange={(e) => {
            onType(e.target.value);
            setActive(0);
            setOpen(true);
          }}
          onFocus={() => setOpen(true)}
          onBlur={() => setOpen(false)}
          onKeyDown={(e) => {
            if (e.key === "ArrowDown" || e.key === "ArrowUp") {
              e.preventDefault();
              setOpen(true);
              const step = e.key === "ArrowDown" ? 1 : -1;
              setActive((current) => (current + step + options.length) % Math.max(options.length, 1));
            } else if (e.key === "Enter" && showing) {
              e.preventDefault();
              choose(active);
            } else if (e.key === "Escape") {
              setOpen(false);
            }
          }}
        />
      </label>
      {open && options.length === 0 && emptyText && (
        <p className="picker-options picker-empty muted" role="status">
          {emptyText}
        </p>
      )}
      {showing && (
        // biome-ignore lint/a11y/noNoninteractiveElementToInteractiveRole: the ARIA combobox pattern's listbox; focus stays in the input and moves through aria-activedescendant.
        <ul className="picker-options" role="listbox" id={listId}>
          {options.map((option, index) => (
            // biome-ignore lint/a11y/useFocusableInteractive: an option of the ARIA combobox pattern, reached through aria-activedescendant and never focused.
            <li
              key={keyOf(option)}
              id={`${listId}-${index}`}
              // biome-ignore lint/a11y/noNoninteractiveElementToInteractiveRole: the ARIA combobox pattern's option.
              role="option"
              aria-selected={index === active}
              className={index === active ? "active" : undefined}
              // Choosing on mouse down, before the input's blur closes the list.
              onMouseDown={(e) => {
                e.preventDefault();
                choose(index);
              }}
              onMouseEnter={() => setActive(index)}
            >
              {renderOption(option)}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
