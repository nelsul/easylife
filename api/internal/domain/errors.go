package domain

// Error is a failure people can be told about. Code names it; the HTTP layer turns it into a
// status and a message in the person's language.
type Error struct{ Code string }

func (e *Error) Error() string { return e.Code }

var (
	// ErrUnauthenticated: no session, or one the account service doesn't know.
	ErrUnauthenticated = &Error{"unauthenticated"}
	// ErrAccountsUnavailable: the account service couldn't be asked.
	ErrAccountsUnavailable = &Error{"accounts_unavailable"}
	// ErrNotFound: the thing doesn't exist, or the person can't see it. A house someone isn't
	// in answers the same as one that doesn't exist.
	ErrNotFound = &Error{"not_found"}
	// ErrOwnerOnly: only the house's owner may do this.
	ErrOwnerOnly = &Error{"owner_only"}
	// ErrOwnerCannotLeave: the owner can't leave or be removed from their own house.
	ErrOwnerCannotLeave = &Error{"owner_cannot_leave"}
	// ErrHouseName: a house name must have 1 to HouseNameMax characters.
	ErrHouseName = &Error{"house_name"}
)
