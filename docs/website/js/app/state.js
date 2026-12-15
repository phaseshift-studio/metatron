/* the machine on screen: a live binding every module reads, assigned only through setActive */

/* the instance on screen; its <main> is the one in the document */
export let active = null;

export function setActive(instance) {
    active = instance;
}
