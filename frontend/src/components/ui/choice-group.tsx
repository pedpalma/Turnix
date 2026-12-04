"use client";

type ChoiceGroupProps<Value extends string> = {
  legend: string;
  name: string;
  options: { value: Value; label: string }[];
  defaultValue: Value;
  onValueChange?: (value: Value) => void;
};

/** Escolha de uma entre poucas opções, todas à vista. */
export function ChoiceGroup<Value extends string>({
  legend,
  name,
  options,
  defaultValue,
  onValueChange,
}: ChoiceGroupProps<Value>) {
  return (
    <fieldset>
      <legend className="mb-1.5 font-medium">{legend}</legend>
      <div className="flex flex-wrap gap-2">
        {options.map(({ value, label }) => (
          <label key={value} className="relative">
            <input
              type="radio"
              name={name}
              value={value}
              defaultChecked={value === defaultValue}
              onChange={() => onValueChange?.(value)}
              className="peer absolute inset-0 size-full cursor-pointer opacity-0"
            />
            <span className="block rounded-full bg-muted px-4.25 py-2.5 transition-colors peer-checked:bg-primary peer-checked:font-medium peer-checked:text-primary-foreground peer-not-checked:peer-hover:bg-border peer-focus-visible:outline-3 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-link">
              {label}
            </span>
          </label>
        ))}
      </div>
    </fieldset>
  );
}
