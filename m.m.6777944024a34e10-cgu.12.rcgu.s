	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.12"
	.def	_ZN3std3sys12thread_local6native4lazy20Storage$LT$T$C$D$GT$16get_or_init_slow17he49e793fbaff0fdfE;
	.scl	2;
	.type	32;
	.endef
	.section	.text$unlikely,"xr",one_only,_ZN3std3sys12thread_local6native4lazy20Storage$LT$T$C$D$GT$16get_or_init_slow17he49e793fbaff0fdfE,unique,0
	.globl	_ZN3std3sys12thread_local6native4lazy20Storage$LT$T$C$D$GT$16get_or_init_slow17he49e793fbaff0fdfE
	.p2align	4
_ZN3std3sys12thread_local6native4lazy20Storage$LT$T$C$D$GT$16get_or_init_slow17he49e793fbaff0fdfE:
.seh_proc _ZN3std3sys12thread_local6native4lazy20Storage$LT$T$C$D$GT$16get_or_init_slow17he49e793fbaff0fdfE
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rax, rcx
	cmp	byte ptr [rcx + 16], 0
	jne	.LBB0_5
	test	rdx, rdx
	je	.LBB0_3
	mov	rcx, qword ptr [rdx + 8]
	mov	r8, rdx
	mov	rdx, qword ptr [rdx + 16]
	test	byte ptr [r8], 1
	mov	qword ptr [r8], 0
	jne	.LBB0_4
.LBB0_3:
	mov	rsi, rax
	call	_ZN3std3sys6random19hashmap_random_keys17h8b2446a0aa56b54dE
	mov	rcx, rax
	mov	rax, rsi
.LBB0_4:
	mov	qword ptr [rax], rcx
	mov	qword ptr [rax + 8], rdx
	mov	byte ptr [rax + 16], 1
.LBB0_5:
	.seh_startepilogue
	add	rsp, 32
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN52_$LT$Q$u20$as$u20$hashbrown..Equivalent$LT$K$GT$$GT$10equivalent17h70924a0243d03871E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN52_$LT$Q$u20$as$u20$hashbrown..Equivalent$LT$K$GT$$GT$10equivalent17h70924a0243d03871E,unique,1
	.globl	_ZN52_$LT$Q$u20$as$u20$hashbrown..Equivalent$LT$K$GT$$GT$10equivalent17h70924a0243d03871E
	.p2align	4
_ZN52_$LT$Q$u20$as$u20$hashbrown..Equivalent$LT$K$GT$$GT$10equivalent17h70924a0243d03871E:
	mov	eax, dword ptr [rcx]
	cmp	eax, dword ptr [rdx]
	sete	al
	ret

	.def	_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$13push_back_mut17he3674098ff9cb099E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$13push_back_mut17he3674098ff9cb099E,unique,2
	.globl	_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$13push_back_mut17he3674098ff9cb099E
	.p2align	4
_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$13push_back_mut17he3674098ff9cb099E:
.seh_proc _ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$13push_back_mut17he3674098ff9cb099E
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	edi, edx
	mov	rsi, rcx
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 24
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB2_2
	mov	rcx, rax
	add	rcx, 16
	mov	dword ptr [rax + 16], edi
	mov	qword ptr [rax], 0
	mov	rdx, qword ptr [rsi + 8]
	mov	qword ptr [rax + 8], rdx
	test	rdx, rdx
	cmove	rdx, rsi
	mov	qword ptr [rdx], rax
	mov	qword ptr [rsi + 8], rax
	inc	qword ptr [rsi + 16]
	mov	rax, rcx
	.seh_startepilogue
	add	rsp, 40
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB2_2:
	mov	ecx, 8
	mov	edx, 24
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
	int3
	.seh_endproc

	.def	_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$9pop_front17hbd46d18405443a1fE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$9pop_front17hbd46d18405443a1fE,unique,3
	.globl	_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$9pop_front17hbd46d18405443a1fE
	.p2align	4
_ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$9pop_front17hbd46d18405443a1fE:
.seh_proc _ZN5alloc11collections11linked_list23LinkedList$LT$T$C$A$GT$9pop_front17hbd46d18405443a1fE
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rax, rcx
	mov	rcx, qword ptr [rcx]
	test	rcx, rcx
	je	.LBB3_3
	mov	rdx, qword ptr [rcx]
	mov	qword ptr [rax], rdx
	test	rdx, rdx
	je	.LBB3_5
	mov	qword ptr [rdx + 8], 0
	jmp	.LBB3_6
.LBB3_3:
	xor	eax, eax
	mov	edx, esi
	.seh_startepilogue
	add	rsp, 32
	pop	rsi
	.seh_endepilogue
	ret
.LBB3_5:
	mov	qword ptr [rax + 8], 0
.LBB3_6:
	dec	qword ptr [rax + 16]
	mov	esi, dword ptr [rcx + 16]
	mov	edx, 24
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	eax, 1
	mov	edx, esi
	.seh_startepilogue
	add	rsp, 32
	pop	rsi
	.seh_endepilogue
	ret
	.seh_endproc

	.def	_ZN98_$LT$alloc..collections..linked_list..LinkedList$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h3f7c053f946b299fE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN98_$LT$alloc..collections..linked_list..LinkedList$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h3f7c053f946b299fE,unique,4
	.globl	_ZN98_$LT$alloc..collections..linked_list..LinkedList$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h3f7c053f946b299fE
	.p2align	4
_ZN98_$LT$alloc..collections..linked_list..LinkedList$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h3f7c053f946b299fE:
.seh_proc _ZN98_$LT$alloc..collections..linked_list..LinkedList$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h3f7c053f946b299fE
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 32
	.seh_stackalloc 32
	.seh_endprologue
	mov	rsi, rcx
	mov	rcx, qword ptr [rcx]
	test	rcx, rcx
	je	.LBB4_5
	mov	rbx, qword ptr [rsi + 16]
	mov	rax, qword ptr [rcx]
	mov	qword ptr [rsi], rax
	test	rax, rax
	je	.LBB4_2
	.p2align	4
.LBB4_3:
	mov	rdi, rax
	mov	qword ptr [rax + 8], 0
	dec	rbx
	mov	qword ptr [rsi + 16], rbx
	mov	edx, 24
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rax, qword ptr [rdi]
	mov	qword ptr [rsi], rax
	mov	rcx, rdi
	test	rax, rax
	jne	.LBB4_3
	jmp	.LBB4_4
.LBB4_5:
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	ret
.LBB4_2:
	mov	rdi, rcx
.LBB4_4:
	mov	qword ptr [rsi + 8], 0
	dec	rbx
	mov	qword ptr [rsi + 16], rbx
	mov	edx, 24
	mov	r8d, 8
	mov	rcx, rdi
	.seh_startepilogue
	add	rsp, 32
	pop	rbx
	pop	rdi
	pop	rsi
	.seh_endepilogue
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	.seh_endproc

