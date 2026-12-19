const intro = document.querySelector("[data-intro]");
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
if (intro && !reducedMotion.matches) {
    let seenIntro = false;
    try {
        seenIntro = sessionStorage.getItem("drex-intro") === "seen";
        sessionStorage.setItem("drex-intro", "seen");
    } catch { }
    if (!seenIntro) {
        intro.hidden = false;
        setTimeout(() => intro.classList.add("leaving"), 520);
        setTimeout(() => { intro.hidden = true; }, 900);
    }
}

if ("IntersectionObserver" in window && !reducedMotion.matches) {
    const observer = new IntersectionObserver(entries => {
        for (const entry of entries) {
            if (!entry.isIntersecting) continue;
            entry.target.classList.remove("waiting");
            observer.unobserve(entry.target);
        }
    }, { threshold: 0.1 });
    for (const element of document.querySelectorAll("[data-reveal]")) {
        if (element.getBoundingClientRect().top < window.innerHeight) continue;
        element.classList.add("waiting");
        observer.observe(element);
    }
}

const art = document.querySelector("[data-art]");
if (art && !reducedMotion.matches && matchMedia("(pointer: fine)").matches) {
    art.addEventListener("pointermove", event => {
        const bounds = art.getBoundingClientRect();
        const x = (event.clientX - bounds.left) / bounds.width - 0.5;
        const y = (event.clientY - bounds.top) / bounds.height - 0.5;
        art.style.setProperty("--tilt-x", `${-y * 6}deg`);
        art.style.setProperty("--tilt-y", `${x * 8}deg`);
    });
    art.addEventListener("pointerleave", () => {
        art.style.removeProperty("--tilt-x");
        art.style.removeProperty("--tilt-y");
    });
}

for (const button of document.querySelectorAll("[data-copy]")) {
    button.addEventListener("click", async () => {
        const value = document.getElementById(button.dataset.copy);
        if (!value) return;
        try {
            await navigator.clipboard.writeText(value.value ?? value.textContent.trim());
            const label = button.textContent;
            button.textContent = "Copied";
            button.disabled = true;
            setTimeout(() => { button.textContent = label; button.disabled = false; }, 1400);
        } catch {
            if (value instanceof HTMLInputElement) value.select();
        }
    });
}

for (const form of document.querySelectorAll("[data-confirm]")) {
    form.addEventListener("submit", event => {
        if (!window.confirm(form.dataset.confirm)) event.preventDefault();
    });
}
