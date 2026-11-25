package rotp.core.api.creature;

/** What a request asks of its slot. */
public sealed interface Directive permits MoveDirective, LookDirective, TargetDirective {
	ControlSlot slot();
}
